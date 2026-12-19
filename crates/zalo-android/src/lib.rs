//! JNI entrypoints exposing `zalo-app` (`BridgeCore`) to Kotlin (`io.zalux.android.bridge.ZaloBridge`).
//! Lock-free read access via `OnceLock<Arc<BridgeCore>>` eliminates global serialization across concurrent photo,
//! history, thread, and message-send calls.

pub mod bridge;

use std::path::PathBuf;
use std::sync::{Arc, Mutex, OnceLock};

use jni::objects::{GlobalRef, JByteArray, JClass, JObject, JShortArray, JString, JValue};
use jni::sys::{jboolean, jint, jlong, JNI_TRUE};
use jni::{JNIEnv, JavaVM};
use serde_json::{json, Value};

use crate::bridge::{format_message_value, BridgeCore};

struct CallbackKeepAlive {
    _jvm: JavaVM,
    _callback: GlobalRef,
}

static BRIDGE: OnceLock<Arc<BridgeCore>> = OnceLock::new();
static CALLBACK_KEEPALIVE: OnceLock<CallbackKeepAlive> = OnceLock::new();
static INIT_LOCK: Mutex<()> = Mutex::new(());

fn with_bridge<R>(f: impl FnOnce(&BridgeCore) -> R) -> Result<R, String> {
    let bridge = BRIDGE
        .get()
        .ok_or_else(|| "ZaloBridge chưa được khởi tạo".to_string())?;
    Ok(f(bridge))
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

    if BRIDGE.get().is_some() {
        return json_to_jstring(&mut env, json!({ "ok": true, "already_init": true }));
    }

    let _init_guard = match INIT_LOCK.lock() {
        Ok(g) => g,
        Err(_) => {
            return json_to_jstring(&mut env, json!({ "ok": false, "error": "init lock poisoned" }));
        }
    };
    if BRIDGE.get().is_some() {
        return json_to_jstring(&mut env, json!({ "ok": true, "already_init": true }));
    }

    let dir_str = jstring_to_rust(&mut env, data_dir);
    let Ok(jvm) = env.get_java_vm() else {
        return json_to_jstring(&mut env, json!({ "ok": false, "error": "get_java_vm failed" }));
    };
    let Ok(cb_ref) = env.new_global_ref(callback) else {
        return json_to_jstring(&mut env, json!({ "ok": false, "error": "new_global_ref failed" }));
    };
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
        Ok(b) => Arc::new(b),
        Err(e) => return json_to_jstring(&mut env, json!({ "ok": false, "error": e })),
    };

    let _ = CALLBACK_KEEPALIVE.set(CallbackKeepAlive {
        _jvm: jvm,
        _callback: cb_ref,
    });
    let _ = BRIDGE.set(bridge);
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
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCreatePoll<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    question: JString<'a>,
    options_json: JString<'a>,
    allow_multi: jboolean,
    allow_add: jboolean,
    is_anonymous: jboolean,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    let q = jstring_to_rust(&mut env, question);
    let opts = jstring_to_rust(&mut env, options_json);
    run_json(&mut env, |b| {
        b.create_poll(
            &gid,
            &q,
            &opts,
            allow_multi == JNI_TRUE,
            allow_add == JNI_TRUE,
            is_anonymous == JNI_TRUE,
        )
    })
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
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSetMuteConversation<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    muted: jboolean,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.set_mute_conversation(&tid, muted == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSetHiddenConversation<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    hidden: jboolean,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.set_hidden_conversation(&tid, hidden == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSearchMessages<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    query: JString<'a>,
    limit: jint,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let q = jstring_to_rust(&mut env, query);
    run_json(&mut env, |b| b.search_messages(&tid, &q, limit.max(1) as usize))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeForwardMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_id: JString<'a>,
    targets_json: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_id);
    let targets = jstring_to_rust(&mut env, targets_json);
    run_json(&mut env, |b| b.forward_message(&tid, &mid, &cid, &targets))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePinMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_id: JString<'a>,
    sender_uid: JString<'a>,
    sender_name: JString<'a>,
    title: JString<'a>,
    msg_type: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_id);
    let suid = jstring_to_rust(&mut env, sender_uid);
    let sname = jstring_to_rust(&mut env, sender_name);
    let ttl = jstring_to_rust(&mut env, title);
    let mt = jstring_to_rust(&mut env, msg_type);
    run_json(&mut env, |b| {
        b.pin_message(&tid, &mid, &cid, &suid, &sname, &ttl, &mt)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeUnpinMessage<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    topic_id: JString<'a>,
    topic_type: jlong,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let top_id = jstring_to_rust(&mut env, topic_id);
    run_json(&mut env, |b| b.unpin_message(&tid, &top_id, topic_type))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGetPinned<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.get_pinned(&tid))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGroupInfo<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    run_json(&mut env, |b| b.group_info(&gid))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeUserProfile<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    uid: JString<'a>,
) -> JString<'a> {
    let u = jstring_to_rust(&mut env, uid);
    run_json(&mut env, |b| b.user_profile(&u))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeFriendRequestsIncoming<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.friend_requests_incoming())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeFindUserByPhone<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    phone: JString<'a>,
) -> JString<'a> {
    let p = jstring_to_rust(&mut env, phone);
    run_json(&mut env, |b| b.find_user_by_phone(&p))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSendFriendRequest<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    to_uid: JString<'a>,
    msg: JString<'a>,
) -> JString<'a> {
    let u = jstring_to_rust(&mut env, to_uid);
    let m = jstring_to_rust(&mut env, msg);
    run_json(&mut env, |b| b.send_friend_request(&u, &m))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeAcceptFriendRequest<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    fid: JString<'a>,
) -> JString<'a> {
    let f = jstring_to_rust(&mut env, fid);
    run_json(&mut env, |b| b.accept_friend_request(&f))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeRejectFriendRequest<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    fid: JString<'a>,
) -> JString<'a> {
    let f = jstring_to_rust(&mut env, fid);
    run_json(&mut env, |b| b.reject_friend_request(&f))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGetDisplaySeen<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.get_display_seen())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSetDisplaySeen<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    show: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.set_display_seen(show == JNI_TRUE))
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
    video: jboolean,
) -> JString<'a> {
    let pid = jstring_to_rust(&mut env, peer_uid);
    let pname = jstring_to_rust(&mut env, peer_name);
    run_json(&mut env, |b| {
        b.call_invite(&pid, &pname, is_group == JNI_TRUE, video == JNI_TRUE)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCallSetCamera<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    on: jboolean,
    is_group: jboolean,
) -> JString<'a> {
    run_json(&mut env, |b| b.call_set_camera(on == JNI_TRUE, is_group == JNI_TRUE))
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

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCheckpointDb<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.checkpoint_db())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTypingStart(
    mut env: JNIEnv,
    _cls: JClass,
    thread_id: JString,
) {
    let tid = jstring_to_rust(&mut env, thread_id);
    let _ = with_bridge(|b| b.typing_start(&tid));
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTypingStop(
    mut env: JNIEnv,
    _cls: JClass,
    thread_id: JString,
) {
    let tid = jstring_to_rust(&mut env, thread_id);
    let _ = with_bridge(|b| b.typing_stop(&tid));
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSaveToCloud<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    msg_id: JString<'a>,
    cli_id: JString<'a>,
    cloud_id: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let mid = jstring_to_rust(&mut env, msg_id);
    let cid = jstring_to_rust(&mut env, cli_id);
    let cloud = jstring_to_rust(&mut env, cloud_id);
    run_json(&mut env, |b| b.save_to_cloud(&tid, &mid, &cid, &cloud))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSendContactCard<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    contact_uid: JString<'a>,
    phone: JString<'a>,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    let uid = jstring_to_rust(&mut env, contact_uid);
    let ph = jstring_to_rust(&mut env, phone);
    run_json(&mut env, |b| b.send_contact_card(&tid, &uid, &ph))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePollDetail<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    poll_id: jlong,
) -> JString<'a> {
    run_json(&mut env, |b| b.poll_detail(poll_id))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePollAddOption<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    poll_id: jlong,
    option_text: JString<'a>,
) -> JString<'a> {
    let text = jstring_to_rust(&mut env, option_text);
    run_json(&mut env, |b| b.poll_add_option(poll_id, &text))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePollLock<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    poll_id: jlong,
) -> JString<'a> {
    run_json(&mut env, |b| b.poll_lock(poll_id))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTodoList<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
) -> JString<'a> {
    run_json(&mut env, |b| b.todo_list())
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTodoCreate<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    content: JString<'a>,
    due_ms: jlong,
    thread_id: JString<'a>,
) -> JString<'a> {
    let c = jstring_to_rust(&mut env, content);
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.todo_create(&c, due_ms, &tid))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTodoUpdateStatus<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    id: JString<'a>,
    done: jboolean,
) -> JString<'a> {
    let i = jstring_to_rust(&mut env, id);
    run_json(&mut env, |b| b.todo_update_status(&i, done == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeTodoDelete<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    id: JString<'a>,
) -> JString<'a> {
    let i = jstring_to_rust(&mut env, id);
    run_json(&mut env, |b| b.todo_delete(&i))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeSetMuteTimed<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    thread_id: JString<'a>,
    action: jlong,
    duration_secs: jlong,
) -> JString<'a> {
    let tid = jstring_to_rust(&mut env, thread_id);
    run_json(&mut env, |b| b.set_mute_timed(&tid, action, duration_secs))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeCreateGroup<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    name: JString<'a>,
    members_json: JString<'a>,
) -> JString<'a> {
    let n = jstring_to_rust(&mut env, name);
    let m = jstring_to_rust(&mut env, members_json);
    run_json(&mut env, |b| b.create_group(&n, &m))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeRenameGroup<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    name: JString<'a>,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    let n = jstring_to_rust(&mut env, name);
    run_json(&mut env, |b| b.rename_group(&gid, &n))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGroupInviteMembers<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    members_json: JString<'a>,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    let m = jstring_to_rust(&mut env, members_json);
    run_json(&mut env, |b| b.group_invite_members(&gid, &m))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGroupRemoveMembers<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    members_json: JString<'a>,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    let m = jstring_to_rust(&mut env, members_json);
    run_json(&mut env, |b| b.group_remove_members(&gid, &m))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGroupLeave<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    silent: jboolean,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    run_json(&mut env, |b| b.group_leave(&gid, silent == JNI_TRUE))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativeGroupLink<'a>(
    mut env: JNIEnv<'a>,
    _cls: JClass<'a>,
    group_id: JString<'a>,
    action: JString<'a>,
) -> JString<'a> {
    let gid = jstring_to_rust(&mut env, group_id);
    let act = jstring_to_rust(&mut env, action);
    run_json(&mut env, |b| b.group_link(&gid, &act))
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePushCallAudio<'a>(
    env: JNIEnv<'a>,
    _cls: JClass<'a>,
    pcm: JShortArray<'a>,
) {
    #[cfg(target_os = "android")]
    {
        if pcm.is_null() {
            return;
        }
        if let Ok(len) = env.get_array_length(&pcm) {
            if len > 0 {
                let mut buf = vec![0i16; len as usize];
                if env.get_short_array_region(&pcm, 0, &mut buf).is_ok() {
                    zalo_media::audio::android_push_mic_pcm(&buf);
                }
            }
        }
    }
    #[cfg(not(target_os = "android"))]
    let _ = (env, pcm);
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePollCallAudio<'a>(
    env: JNIEnv<'a>,
    _cls: JClass<'a>,
    timeout_ms: jint,
) -> JShortArray<'a> {
    #[cfg(target_os = "android")]
    {
        if let Some(samples) = zalo_media::audio::android_poll_speaker_pcm(timeout_ms.max(5) as u64)
        {
            if let Ok(arr) = env.new_short_array(samples.len() as i32) {
                if env.set_short_array_region(&arr, 0, &samples).is_ok() {
                    return arr;
                }
            }
        }
        JShortArray::default()
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = (env, timeout_ms);
        JShortArray::default()
    }
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePushCallVideo<'a>(
    env: JNIEnv<'a>,
    _cls: JClass<'a>,
    nal: JByteArray<'a>,
) {
    #[cfg(target_os = "android")]
    {
        if nal.is_null() {
            return;
        }
        if let Ok(bytes) = env.convert_byte_array(&nal) {
            zalo_media::video::android_push_video_nal(&bytes);
        }
    }
    #[cfg(not(target_os = "android"))]
    let _ = (env, nal);
}

#[no_mangle]
pub extern "system" fn Java_io_zalux_android_bridge_ZaloBridge_nativePollCallVideo<'a>(
    env: JNIEnv<'a>,
    _cls: JClass<'a>,
    timeout_ms: jint,
) -> JByteArray<'a> {
    #[cfg(target_os = "android")]
    {
        if let Some((au, is_hevc)) =
            zalo_app::call_video::android_poll_video_rx(timeout_ms.max(5) as u64)
        {
            let mut framed = Vec::with_capacity(1 + au.len());
            framed.push(if is_hevc { 1 } else { 0 });
            framed.extend_from_slice(&au);
            return env
                .byte_array_from_slice(&framed)
                .unwrap_or_else(|_| JByteArray::default());
        }
        JByteArray::default()
    }
    #[cfg(not(target_os = "android"))]
    {
        let _ = (env, timeout_ms);
        JByteArray::default()
    }
}
