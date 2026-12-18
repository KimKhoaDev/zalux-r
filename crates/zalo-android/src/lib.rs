//! JNI entrypoints exposing `zalo-app` (`BridgeCore`) to Kotlin (`io.zalux.android.bridge.ZaloBridge`).

pub mod bridge;

use std::path::PathBuf;
use std::sync::{Mutex, OnceLock};

use jni::objects::{GlobalRef, JByteArray, JClass, JObject, JString, JValue};
use jni::sys::{jboolean, jint, jlong, JNI_TRUE};
use jni::{JNIEnv, JavaVM};
use serde_json::{json, Value};

use crate::bridge::{format_message_value, BridgeCore};

struct RuntimeHolder {
    bridge: BridgeCore,
    _jvm: JavaVM,
    _callback: GlobalRef,
}

static HOLDER: OnceLock<Mutex<Option<RuntimeHolder>>> = OnceLock::new();

fn holder_lock() -> &'static Mutex<Option<RuntimeHolder>> {
    HOLDER.get_or_init(|| Mutex::new(None))
}

fn with_bridge<R>(f: impl FnOnce(&BridgeCore) -> R) -> Result<R, String> {
    let guard = holder_lock()
        .lock()
        .map_err(|_| "bridge lock poisoned".to_string())?;
    let holder = guard
        .as_ref()
        .ok_or_else(|| "ZaloBridge chưa được khởi tạo".to_string())?;
    Ok(f(&holder.bridge))
}

fn jstring_to_rust(env: &mut JNIEnv, s: JString) -> String {
    if s.is_null() {
        return String::new();
    }
    env.get_string(&s)
        .map(|js| js.to_string_lossy().into_owned())
        .unwrap_or_default()
}

fn rust_to_jstring<'a>(env: &mut JNIEnv<'a>, s: &str) -> JString<'a> {
    env.new_string(s)
        .unwrap_or_else(|_| env.new_string("{}").expect("alloc empty jstring"))
}

fn json_to_jstring<'a>(env: &mut JNIEnv<'a>, v: Value) -> JString<'a> {
    let text = serde_json::to_string(&v).unwrap_or_else(|_| "{}".to_string());
    rust_to_jstring(env, &text)
}

fn run_json<'a>(env: &mut JNIEnv<'a>, f: impl FnOnce(&BridgeCore) -> Value) -> JString<'a> {
    let val = match with_bridge(f) {
        Ok(v) => v,
        Err(e) => json!({ "ok": false, "error": e }),
    };
    json_to_jstring(env, val)
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeInit<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    data_dir: JString<'a>,
    callback: JObject<'a>,
) -> JString<'a> {
    #[cfg(target_os = "android")]
    android_logger::init_once(
        android_logger::Config::default()
            .with_max_level(log::LevelFilter::Info)
            .with_tag("Zalux"),
    );

    let dir_str = jstring_to_rust(&mut env, data_dir);
    let Ok(jvm) = env.get_java_vm() else {
        return json_to_jstring(&mut env, json!({ "ok": false, "error": "get_java_vm failed" }));
    };
    let Ok(cb_ref) = env.new_global_ref(callback) else {
        return json_to_jstring(&mut env, json!({ "ok": false, "error": "new_global_ref failed" }));
    };

    let mut slot = match holder_lock().lock() {
        Ok(g) => g,
        Err(_) => {
            return json_to_jstring(&mut env, json!({ "ok": false, "error": "lock poisoned" }));
        }
    };
    if slot.is_some() {
        return json_to_jstring(&mut env, json!({ "ok": true, "already_init": true }));
    }

    let jvm_ev = match env.get_java_vm() {
        Ok(v) => v,
        Err(e) => {
            return json_to_jstring(&mut env, json!({ "ok": false, "error": e.to_string() }));
        }
    };
    let cb_ev = cb_ref.clone();

    let bridge = match BridgeCore::init(PathBuf::from(dir_str), move |event, payload_json| {
        let Ok(mut jenv) = jvm_ev.attach_current_thread() else {
            return;
        };
        let mut final_payload = payload_json;
        if event == "chat-event" {
            if let Ok(mut parsed) = serde_json::from_str::<Value>(&final_payload) {
                if parsed.get("type").and_then(|x| x.as_str()) == Some("message") {
                    let msg_formatted = format_message_value(&parsed);
                    if let Some(obj) = parsed.as_object_mut() {
                        obj.insert("formatted".into(), msg_formatted);
                    }
                    final_payload = serde_json::to_string(&parsed).unwrap_or(final_payload);
                }
            }
        }
        let Ok(j_ev) = jenv.new_string(&event) else {
            return;
        };
        let Ok(j_pay) = jenv.new_string(&final_payload) else {
            return;
        };
        let _ = jenv.call_method(
            cb_ev.as_obj(),
            "onEvent",
            "(Ljava/lang/String;Ljava/lang/String;)V",
            &[JValue::Object(&j_ev), JValue::Object(&j_pay)],
        );
    }) {
        Ok(b) => b,
        Err(e) => return json_to_jstring(&mut env, json!({ "ok": false, "error": e })),
    };

    *slot = Some(RuntimeHolder {
        bridge,
        _jvm: jvm,
        _callback: cb_ref,
    });
    json_to_jstring(&mut env, json!({ "ok": true }))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeRestore<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.restore())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeQrStart<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.qr_start())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeQrCancel<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.qr_cancel())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeLogout<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    wipe: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.logout(wipe == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeOwnProfile<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.own_profile())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeThreadsLocal<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.threads_local())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeThreadsRemote<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.threads_remote())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeHistoryLocal<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    before_ts: jlong,
    limit: jint,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let before = if before_ts > 0 { Some(before_ts) } else { None };
    run_json(&mut env, |b| b.history_local(&tid, before, limit.max(1) as u32))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeHistoryRemote<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    before_ts: jlong,
    limit: jint,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let before = if before_ts > 0 { Some(before_ts) } else { None };
    run_json(&mut env, |b| b.history_remote(&tid, before, limit.max(1) as u32))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeMarkRead(
    mut env: JNIEnv,
    _cls: JClass,
    thread_id: JString,
) {
    let tid = jstring_to_rust(&mut env, thread_id);
    let _ = with_bridge(|b| b.mark_read(&tid));
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSendText<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    text: JString<'a>,
    quote_json: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let txt = jstring_to_rust(&mut env, text);
    let quote = jstring_to_rust(&mut env, quote_json);
    run_json(&mut env, |b| b.send_text(&tid, &txt, &quote))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSendFile<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    path: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let file_path = jstring_to_rust(&mut env, path);
    run_json(&mut env, |b| b.send_file(&tid, &file_path))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSendReaction<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_msg_id: JString<'a>,
    emoji: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_msg_id);
    let em = jstring_to_rust(&mut env, emoji);
    run_json(&mut env, |b| b.send_reaction(&tid, &mid, &cid, &em))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeRecallMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_msg_id: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_msg_id);
    run_json(&mut env, |b| b.recall_message(&tid, &mid, &cid))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeDeleteMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_msg_id: JString<'a>,
    uid_from: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_msg_id);
    let uid = jstring_to_rust(&mut env, uid_from);
    run_json(&mut env, |b| b.delete_message(&tid, &mid, &cid, &uid))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeVotePoll<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    poll_id: jlong,
    option_id: jlong,
) -> JString<'a> {
    run_json(&mut env, |b| b.vote_poll(poll_id, option_id))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSetPinConversation<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    pinned: jboolean,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.set_pin_conversation(&tid, pinned == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeFriendsList<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    force: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.friends_list(force == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSyncStart<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    full: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.sync_start(full == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSyncCancel<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.sync_cancel())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSyncStatus<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.sync_status())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeFetchPhotoBytes<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    url: JString<'a>,
) -> JByteArray<'a> {
    let url_str = jstring_to_rust(&mut env, url);
    let bytes = with_bridge(|b| b.fetch_photo_bytes(&url_str))
        .ok()
        .flatten();
    match bytes {
        Some(data) => env
            .byte_array_from_slice(&data)
            .unwrap_or_else(|_| JByteArray::default()),
        None => JByteArray::default(),
    }
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallInvite<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    peer_uid: JString<'a>,
    peer_name: JString<'a>,
    is_group: jboolean,
) -> JString<'a> {
    let pid = jstring_to_rust(&mut env, peer_uid);
    let pname = jstring_to_rust(&mut env, peer_name);
    run_json(&mut env, |b| b.call_invite(&pid, &pname, is_group == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallAccept<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    is_group: jboolean,
) -> JString<'a> {
    let cid = jstring_to_rust(&mut env, call_id);
    run_json(&mut env, |b| b.call_accept(&cid, is_group == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallDecline<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    call_id: JString<'a>,
    is_group: jboolean,
) -> JString<'a> {
    let cid = jstring_to_rust(&mut env, call_id);
    run_json(&mut env, |b| b.call_decline(&cid, is_group == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallHangup<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    is_group: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.call_hangup(is_group == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallMute(
    mut env: JNIEnv,
    _cls: JClass,
    call_id: JString,
    muted: jboolean,
    is_group: jboolean,
) {
    let cid = jstring_to_rust(&mut env, call_id);
    let _ = with_bridge(|b| b.call_mute(&cid, muted == JNI_TRUE, is_group == JNI_TRUE));
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallSpeaker(
    _env: JNIEnv,
    _cls: JClass,
    speaker_off: jboolean,
    is_group: jboolean,
) {
    let _ = with_bridge(|b| b.call_speaker(speaker_off == JNI_TRUE, is_group == JNI_TRUE));
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeShrinkMemory(
    _env: JNIEnv,
    _cls: JClass,
) {
    let _ = with_bridge(|b| b.shrink_memory());
}
