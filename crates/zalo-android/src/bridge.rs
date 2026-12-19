//! Rust-side business-logic bridge over `zalo-app` for Android JNI callers.

use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::Arc;

use serde_json::{json, Value};
use tokio::sync::mpsc::unbounded_channel;
use zalo_app::rich::{rich_from_content, RichBlock};
use zalo_app::AppCore;

pub struct BridgeCore {
    pub rt: Arc<tokio::runtime::Runtime>,
    pub core: Arc<AppCore>,
}

impl BridgeCore {
    pub fn init(
        data_dir: PathBuf,
        on_event: impl Fn(String, String) + Send + Sync + 'static,
    ) -> Result<Self, String> {
        let rt = Arc::new(
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(
                    std::thread::available_parallelism()
                        .map(|n| n.get().clamp(4, 8))
                        .unwrap_or(6),
                )
                .max_blocking_threads(16)
                .thread_keep_alive(std::time::Duration::from_secs(30))
                .enable_all()
                .build()
                .map_err(|e| format!("tokio runtime: {e}"))?,
        );

        let (tx, mut rx) = unbounded_channel::<(String, Value)>();
        let core = Arc::new(AppCore::new(data_dir, tx)?);

        rt.spawn(async move {
            while let Some((event, mut payload)) = rx.recv().await {
                if event == "qr-status" {
                    if let Some(obj) = payload.as_object_mut() {
                        if let Some(img) = obj.get("qr_image").and_then(|v| v.as_str()) {
                            let clean = strip_data_uri_prefix(img);
                            obj.insert("qr_image".into(), Value::String(clean));
                        }
                    }
                }
                let json_str = serde_json::to_string(&payload).unwrap_or_else(|_| "{}".to_string());
                on_event(event, json_str);
            }
        });

        Ok(Self { rt, core })
    }

    pub fn restore(&self) -> Value {
        self.rt.block_on(async {
            let v = self.core.session_status().await;
            let logged_in = v.get("logged_in").and_then(|x| x.as_bool()).unwrap_or(false);
            let uid = json_str(v.get("uid"));
            json!({ "ok": true, "logged_in": logged_in, "uid": uid })
        })
    }

    pub fn qr_start(&self) -> Value {
        self.rt.block_on(async {
            match self.core.qr_start().await {
                Ok(v) => {
                    let qr_image = v
                        .get("qr_image")
                        .and_then(|x| x.as_str())
                        .map(strip_data_uri_prefix)
                        .unwrap_or_default();
                    json!({ "ok": true, "qr_image": qr_image })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn qr_cancel(&self) -> Value {
        self.rt.block_on(async {
            match self.core.qr_cancel().await {
                Ok(()) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn logout(&self, wipe: bool) -> Value {
        self.rt.block_on(async {
            match self.core.logout(wipe).await {
                Ok(()) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn own_profile(&self) -> Value {
        self.rt.block_on(async {
            match self.core.own_profile().await {
                Ok(v) => json!({
                    "ok": true,
                    "uid": json_str(v.get("uid")),
                    "name": json_str(v.get("name")),
                    "avatar": json_str(v.get("avatar")),
                    "phone": json_str(v.get("phone")),
                    "status": json_str(v.get("status")),
                }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn threads_local(&self) -> Value {
        let items = self.build_local_threads();
        json!({ "ok": true, "threads": items })
    }

    pub fn threads_remote(&self) -> Value {
        self.rt.block_on(async {
            let (threads_res, pins_res, hidden_res, archived_res) = tokio::join!(
                self.core.threads(),
                self.core.get_pin_conversations(),
                self.core.get_hidden_conversations(),
                self.core.get_archived_conversations(),
            );
            let vals = match threads_res {
                Ok(v) => v,
                Err(e) => {
                    let local = self.build_local_threads();
                    return json!({
                        "ok": false,
                        "error": e,
                        "threads": local,
                    });
                }
            };

            let pins_ok = pins_res.is_ok();
            let pin_ids = pins_res
                .ok()
                .map(|v| parse_pin_ids(&v))
                .unwrap_or_default();
            if pins_ok {
                self.core.sync_pinned_flags(&pin_ids);
            }
            let hidden_ids: HashSet<String> = hidden_res
                .ok()
                .map(|v| extract_id_list(&v, &["threads", "hidden_convers", "conversations", "data"]))
                .unwrap_or_default()
                .into_iter()
                .collect();
            let archived_ids: HashSet<String> = archived_res
                .ok()
                .map(|v| extract_id_list(&v, &["ids", "items", "conversations", "threads", "data"]))
                .unwrap_or_default()
                .into_iter()
                .collect();

            let mut out: Vec<Value> = vals
                .iter()
                .map(|v| format_remote_thread(v, &pin_ids, &hidden_ids, &archived_ids))
                .filter(|t| !json_str(t.get("id")).is_empty())
                .collect();
            sort_thread_values(&mut out);
            json!({ "ok": true, "threads": out })
        })
    }

    pub fn history_local(&self, thread_id: &str, before_ts: Option<i64>, limit: u32) -> Value {
        let limit = limit.clamp(1, 200);
        match self.core.history_local(thread_id, before_ts, None, limit) {
            Ok(vals) => {
                let items: Vec<Value> = vals.iter().map(format_message_value).collect();
                json!({ "ok": true, "messages": items })
            }
            Err(e) => err_json(e),
        }
    }

    pub fn history_remote(&self, thread_id: &str, before_ts: Option<i64>, limit: u32) -> Value {
        let limit = limit.clamp(1, 200);
        self.rt.block_on(async {
            match self.core.history(thread_id, before_ts, None, limit).await {
                Ok(vals) => {
                    if before_ts.is_none() {
                        if let Some(last_id) = self.core.latest_msg_id(thread_id) {
                            let _ = self.core.mark_seen(thread_id, &[last_id]).await;
                        }
                    }
                    let items: Vec<Value> = vals.iter().map(format_message_value).collect();
                    json!({ "ok": true, "messages": items })
                }
                Err(e) => {
                    let fallback = self
                        .core
                        .history_local(thread_id, before_ts, None, limit)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": false, "error": e, "messages": fallback })
                }
            }
        })
    }

    pub fn mark_read(&self, thread_id: &str) {
        self.core.mark_thread_read(thread_id);
        let tid = thread_id.to_string();
        let core = Arc::clone(&self.core);
        self.rt.spawn(async move {
            if let Some(last_id) = core.latest_msg_id(&tid) {
                let _ = core.mark_seen(&tid, &[last_id]).await;
            }
        });
    }

    pub fn send_text(&self, thread_id: &str, text: &str, quote_json: &str) -> Value {
        let quote: Option<Value> = if quote_json.trim().is_empty() {
            None
        } else {
            serde_json::from_str(quote_json).ok()
        };
        self.rt.block_on(async {
            match self.core.send_text_with(thread_id, text, quote, None).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn send_file(&self, thread_id: &str, path: &str) -> Value {
        self.rt.block_on(async {
            match self.core.send_file(thread_id, path).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn send_reaction(
        &self,
        thread_id: &str,
        msg_id: &str,
        cli_msg_id: &str,
        emoji: &str,
    ) -> Value {
        self.rt.block_on(async {
            match self
                .core
                .send_reaction(thread_id, msg_id, cli_msg_id, emoji)
                .await
            {
                Ok(_) => {
                    let items = self
                        .core
                        .history_local(thread_id, None, None, 30)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": true, "messages": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn recall_message(&self, thread_id: &str, msg_id: &str, cli_msg_id: &str) -> Value {
        self.rt.block_on(async {
            match self.core.recall_message(thread_id, msg_id, cli_msg_id).await {
                Ok(_) => {
                    let items = self
                        .core
                        .history_local(thread_id, None, None, 30)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": true, "messages": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn delete_message(
        &self,
        thread_id: &str,
        msg_id: &str,
        cli_msg_id: &str,
        uid_from: &str,
    ) -> Value {
        self.rt.block_on(async {
            match self
                .core
                .delete_message(thread_id, msg_id, cli_msg_id, uid_from, true)
                .await
            {
                Ok(_) => {
                    let items = self
                        .core
                        .history_local(thread_id, None, None, 30)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": true, "messages": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn vote_poll(&self, poll_id: i64, option_id: i64) -> Value {
        self.rt.block_on(async {
            match self.core.poll_vote(poll_id, &[option_id]).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn create_poll(
        &self,
        group_id: &str,
        question: &str,
        options_json: &str,
        allow_multi: bool,
        allow_add: bool,
        is_anonymous: bool,
    ) -> Value {
        let options: Vec<String> = serde_json::from_str::<Vec<String>>(options_json)
            .unwrap_or_else(|_| {
                options_json
                    .lines()
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                    .collect()
            });
        self.rt.block_on(async {
            match self
                .core
                .poll_create(
                    group_id,
                    question,
                    &options,
                    allow_multi,
                    allow_add,
                    false,
                    is_anonymous,
                    0,
                )
                .await
            {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn set_pin_conversation(&self, thread_id: &str, pinned: bool) -> Value {
        self.rt.block_on(async {
            match self.core.set_pin_conversation(thread_id, pinned).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn set_mute_conversation(&self, thread_id: &str, muted: bool) -> Value {
        let action = if muted { 1 } else { 3 };
        let duration = if muted { -1 } else { 0 };
        self.rt.block_on(async {
            match self.core.set_mute(thread_id, action, duration).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn set_hidden_conversation(&self, thread_id: &str, hidden: bool) -> Value {
        self.rt.block_on(async {
            match self.core.set_hidden(thread_id, hidden).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn search_messages(&self, thread_id: &str, query: &str, limit: usize) -> Value {
        let tid_opt = {
            let t = thread_id.trim();
            if t.is_empty() {
                None
            } else {
                Some(t)
            }
        };
        let cap = limit.clamp(1, 80);
        match self.core.search_messages(tid_opt, query, cap) {
            Ok(rows) => {
                let items: Vec<Value> = rows
                    .into_iter()
                    .map(|r| {
                        json!({
                            "thread_id": json_str(r.get("thread_id")),
                            "from_me": json_str(r.get("from")) == "me",
                            "sender": json_str(r.get("sender")),
                            "text": json_str(r.get("text")),
                            "ts": r.get("ts").and_then(|x| x.as_i64()).unwrap_or(0),
                            "msg_type": json_str(r.get("msg_type")),
                            "msg_id": json_str(r.get("msgId")),
                            "cli_id": json_str(r.get("cliMsgId")),
                        })
                    })
                    .collect();
                json!({ "ok": true, "results": items })
            }
            Err(e) => err_json(e),
        }
    }

    pub fn forward_message(
        &self,
        thread_id: &str,
        msg_id: &str,
        cli_id: &str,
        targets_raw: &str,
    ) -> Value {
        let targets: Vec<String> = serde_json::from_str::<Vec<String>>(targets_raw)
            .unwrap_or_else(|_| {
                targets_raw
                    .split(',')
                    .map(|s| s.trim().to_string())
                    .filter(|s| !s.is_empty())
                    .collect()
            });
        self.rt.block_on(async {
            match self
                .core
                .forward_message_by_id(thread_id, msg_id, cli_id, &targets)
                .await
            {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn pin_message(
        &self,
        thread_id: &str,
        msg_id: &str,
        cli_id: &str,
        sender_uid: &str,
        sender_name: &str,
        title: &str,
        msg_type: &str,
    ) -> Value {
        let mt = if msg_type.trim().is_empty() {
            "text"
        } else {
            msg_type
        };
        let clean_title = if title.trim().is_empty() {
            "[Tin nhắn]"
        } else {
            title.trim()
        };
        self.rt.block_on(async {
            match self
                .core
                .pin_message(
                    thread_id,
                    msg_id,
                    cli_id,
                    sender_uid,
                    sender_name,
                    clean_title,
                    mt,
                    "",
                    2,
                    1,
                )
                .await
            {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn unpin_message(&self, thread_id: &str, topic_id: &str, topic_type: i64) -> Value {
        let tt = if topic_type <= 0 { 2 } else { topic_type };
        self.rt.block_on(async {
            match self.core.unpin_message(thread_id, topic_id, tt).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn get_pinned(&self, thread_id: &str) -> Value {
        self.rt.block_on(async {
            match self.core.get_pinned(thread_id).await {
                Ok(v) => {
                    let items = v
                        .get("items")
                        .and_then(|x| x.as_array())
                        .cloned()
                        .unwrap_or_default();
                    json!({ "ok": true, "items": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn group_info(&self, group_id: &str) -> Value {
        self.rt.block_on(async {
            match self.core.group_info(group_id).await {
                Ok(v) => json!({ "ok": true, "group": v }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn user_profile(&self, uid: &str) -> Value {
        self.rt.block_on(async {
            match self.core.user_profile(uid).await {
                Ok(v) => json!({ "ok": true, "profile": v }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn friend_requests_incoming(&self) -> Value {
        self.rt.block_on(async {
            match self.core.friend_requests_incoming().await {
                Ok(items) => json!({ "ok": true, "requests": items }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn find_user_by_phone(&self, phone: &str) -> Value {
        self.rt.block_on(async {
            match self.core.find_user_by_phone(phone).await {
                Ok(prof) => json!({ "ok": true, "profile": prof }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn send_friend_request(&self, to_uid: &str, msg: &str) -> Value {
        self.rt.block_on(async {
            match self.core.send_friend_request(to_uid, msg).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn accept_friend_request(&self, fid: &str) -> Value {
        self.rt.block_on(async {
            match self.core.accept_friend_request(fid).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn reject_friend_request(&self, fid: &str) -> Value {
        self.rt.block_on(async {
            match self.core.reject_friend_request(fid).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn get_display_seen(&self) -> Value {
        self.rt.block_on(async {
            match self.core.get_account_display_seen().await {
                Ok(show) => json!({ "ok": true, "display_seen": show }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn set_display_seen(&self, show: bool) -> Value {
        self.rt.block_on(async {
            match self.core.set_account_display_seen(show).await {
                Ok(()) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn friends_list(&self, force: bool) -> Value {
        self.rt.block_on(async {
            match self.core.friends_list_refresh(force).await {
                Ok(rows) => {
                    let items: Vec<Value> = rows
                        .into_iter()
                        .filter_map(|v| {
                            let uid = json_str(v.get("uid"));
                            if uid.is_empty() {
                                return None;
                            }
                            Some(json!({
                                "uid": uid,
                                "name": json_str(v.get("name")),
                                "avatar": json_str(v.get("avatar")),
                                "online": v.get("online").and_then(|x| x.as_bool()).unwrap_or(false),
                                "status": json_str(v.get("status")),
                            }))
                        })
                        .collect();
                    json!({ "ok": true, "friends": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn sync_start(&self, full: bool) -> Value {
        self.rt.block_on(async {
            let res = if full {
                zalo_app::sync::start_full(&self.core).await
            } else {
                zalo_app::sync::start(&self.core).await
            };
            match res {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn sync_cancel(&self) -> Value {
        self.rt.block_on(async {
            match zalo_app::sync::cancel(&self.core).await {
                Ok(()) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn sync_status(&self) -> Value {
        match zalo_app::sync::status(&self.core.sync) {
            Ok(v) => json!({ "ok": true, "data": v }),
            Err(e) => err_json(e),
        }
    }

    pub fn fetch_photo_bytes(&self, url: &str) -> Option<Vec<u8>> {
        if url.trim().is_empty() {
            return None;
        }
        self.rt.block_on(async { self.core.photo_raw(url).await.ok() })
    }

    pub fn call_invite(&self, peer_uid: &str, peer_name: &str, is_group: bool, video: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                match zalo_app::group_engine::start(
                    &self.core,
                    peer_uid,
                    peer_name,
                    "",
                    video,
                    &[],
                )
                .await
                {
                    Ok(_) => ok_json(),
                    Err(e) => err_json(e),
                }
            } else {
                match zalo_app::call_engine::invite(&self.core, peer_uid, video) {
                    Ok(cid) => json!({ "ok": true, "call_id": cid.to_string() }),
                    Err(e) => err_json(e),
                }
            }
        })
    }

    pub fn call_accept(&self, call_id: &str, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                match zalo_app::group_engine::accept(&self.core, call_id).await {
                    Ok(_) => ok_json(),
                    Err(e) => err_json(e),
                }
            } else {
                match call_id
                    .parse::<u64>()
                    .map_err(|_| "call_id không hợp lệ".to_string())
                    .and_then(|id| zalo_app::call_engine::accept(&self.core, id))
                {
                    Ok(()) => ok_json(),
                    Err(e) => err_json(e),
                }
            }
        })
    }

    pub fn call_set_camera(&self, on: bool, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                match zalo_app::group_engine::set_camera(&self.core, on).await {
                    Ok(_) => ok_json(),
                    Err(e) => err_json(e),
                }
            } else {
                zalo_app::call_engine::set_camera(&self.core, on);
                ok_json()
            }
        })
    }

    pub fn call_decline(&self, call_id: &str, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                let _ = zalo_app::group_engine::decline(&self.core, call_id).await;
            } else if let Ok(id) = call_id.parse::<u64>() {
                zalo_app::call_engine::decline(&self.core, id);
            }
            #[cfg(target_os = "android")]
            {
                zalo_media::audio::android_clear_audio_queues();
                zalo_media::video::android_clear_video_tx();
                zalo_app::call_video::android_clear_video_rx();
            }
            ok_json()
        })
    }

    pub fn call_hangup(&self, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                let _ = zalo_app::group_engine::hangup(&self.core).await;
            } else {
                zalo_app::call_engine::hangup(&self.core);
            }
            #[cfg(target_os = "android")]
            {
                zalo_media::audio::android_clear_audio_queues();
                zalo_media::video::android_clear_video_tx();
                zalo_app::call_video::android_clear_video_rx();
            }
            ok_json()
        })
    }

    pub fn call_mute(&self, call_id: &str, muted: bool, is_group: bool) {
        self.rt.block_on(async {
            if is_group {
                let _ = zalo_app::group_engine::set_muted(&self.core, muted).await;
            } else if let Ok(id) = call_id.parse::<u64>() {
                zalo_app::call_engine::mute(&self.core, id, muted);
            }
        });
    }

    pub fn call_speaker(&self, speaker_off: bool, is_group: bool) {
        self.rt.block_on(async {
            if is_group {
                let _ = zalo_app::group_engine::set_speaker_off(&self.core, speaker_off).await;
            } else {
                zalo_app::call_engine::set_speaker_off(&self.core, speaker_off);
            }
        });
    }

    pub fn shrink_memory(&self) {
        self.core.db.shrink_memory();
    }

    pub fn checkpoint_db(&self) -> Value {
        self.core.db.checkpoint();
        ok_json()
    }

    pub fn typing_start(&self, thread_id: &str) {
        let tid = thread_id.trim().to_string();
        if tid.is_empty() {
            return;
        }
        let core = self.core.clone();
        self.rt.spawn(async move {
            let _ = core.typing_start(&tid).await;
        });
    }

    pub fn typing_stop(&self, thread_id: &str) {
        let tid = thread_id.trim().to_string();
        if tid.is_empty() {
            return;
        }
        let core = self.core.clone();
        self.rt.spawn(async move {
            let _ = core.typing_stop(&tid).await;
        });
    }

    pub fn save_to_cloud(
        &self,
        thread_id: &str,
        msg_id: &str,
        cli_id: &str,
        cloud_id: &str,
    ) -> Value {
        self.rt.block_on(async {
            match self
                .core
                .forward_message_by_id_to_cloud(thread_id, msg_id, cli_id, cloud_id)
                .await
            {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn send_contact_card(&self, thread_id: &str, contact_uid: &str, phone: &str) -> Value {
        self.rt.block_on(async {
            let ph = phone.trim();
            let opt_ph = if ph.is_empty() { None } else { Some(ph) };
            match self.core.send_contact_card(thread_id, contact_uid, opt_ph).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn poll_detail(&self, poll_id: i64) -> Value {
        self.rt.block_on(async {
            match self.core.poll_detail(poll_id).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn poll_add_option(&self, poll_id: i64, option_text: &str) -> Value {
        self.rt.block_on(async {
            let text = option_text.trim();
            if text.is_empty() {
                return err_json("Thiếu nội dung phương án");
            }
            match self.core.poll_add_option(poll_id, &[text.to_string()], &[]).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn poll_lock(&self, poll_id: i64) -> Value {
        self.rt.block_on(async {
            match self.core.poll_lock(poll_id).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn todo_list(&self) -> Value {
        self.rt.block_on(async {
            match self.core.todo_list().await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn todo_create(&self, content: &str, due_ms: i64, thread_id: &str) -> Value {
        self.rt.block_on(async {
            let tid = if thread_id.trim().is_empty() {
                None
            } else {
                Some(thread_id.trim())
            };
            match self.core.todo_create(content, &[], due_ms, tid).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn todo_update_status(&self, id: &str, done: bool) -> Value {
        self.rt.block_on(async {
            match self.core.todo_update_status(id, done).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn todo_delete(&self, id: &str) -> Value {
        self.rt.block_on(async {
            match self.core.todo_delete(id).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn set_mute_timed(&self, thread_id: &str, action: i64, duration_secs: i64) -> Value {
        self.rt.block_on(async {
            match self.core.set_mute(thread_id, action, duration_secs).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn create_group(&self, name: &str, members_json: &str) -> Value {
        self.rt.block_on(async {
            let members: Vec<String> = serde_json::from_str(members_json).unwrap_or_default();
            match self.core.create_group(name, &members).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn rename_group(&self, group_id: &str, name: &str) -> Value {
        self.rt.block_on(async {
            match self.core.rename_group(group_id, name).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn group_invite_members(&self, group_id: &str, members_json: &str) -> Value {
        self.rt.block_on(async {
            let members: Vec<String> = serde_json::from_str(members_json).unwrap_or_default();
            match self.core.group_invite_members(group_id, &members).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn group_remove_members(&self, group_id: &str, members_json: &str) -> Value {
        self.rt.block_on(async {
            let members: Vec<String> = serde_json::from_str(members_json).unwrap_or_default();
            match self.core.group_remove_members(group_id, &members).await {
                Ok(data) => json!({ "ok": true, "data": data }),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn group_leave(&self, group_id: &str, silent: bool) -> Value {
        self.rt.block_on(async {
            match self.core.group_leave(group_id, silent).await {
                Ok(_) => ok_json(),
                Err(e) => err_json(e),
            }
        })
    }

    pub fn group_link(&self, group_id: &str, action: &str) -> Value {
        self.rt.block_on(async {
            match self.core.group_link(group_id, action).await {
                Ok(link) => json!({ "ok": true, "link": link }),
                Err(e) => err_json(e),
            }
        })
    }

    fn build_local_threads(&self) -> Vec<Value> {
        let convs = self.core.db.conversations();
        if convs.is_empty() {
            return Vec::new();
        }
        let names = self.core.db.user_names();
        let aliases: HashMap<String, String> = self
            .core
            .db
            .setting("user_aliases")
            .and_then(|s| serde_json::from_str(&s).ok())
            .unwrap_or_default();
        let muted_set = self.core.db.server_muted_ids();
        let ids: Vec<String> = convs
            .iter()
            .filter(|r| !r.id.trim().is_empty() && r.id != "0")
            .map(|r| r.id.clone())
            .collect();
        let (previews, sender_meta) = self.core.db.latest_preview_and_sender_batch(&ids, &names);

        let mut out: Vec<Value> = convs
            .into_iter()
            .filter(|r| !r.id.trim().is_empty() && r.id != "0")
            .map(|r| {
                let is_group = r.conv_type == "group";
                let is_oa = r.conv_type == "oa";
                let is_cloud = r.conv_type == "cloud";
                let alias = if !is_group {
                    aliases
                        .get(&r.id)
                        .map(|s| s.trim().to_string())
                        .filter(|s| !s.is_empty())
                } else {
                    None
                };
                let name = if let Some(ref al) = alias {
                    al.clone()
                } else if !r.name.trim().is_empty() {
                    r.name.clone()
                } else if let Some(n) = names.get(&r.id).filter(|s| !s.trim().is_empty()) {
                    n.clone()
                } else if is_cloud {
                    "Cloud của tôi".to_string()
                } else {
                    r.id.clone()
                };
                let (last, last_ts) = if let Some((_mt, text, ts, dir, sender)) = previews.get(&r.id)
                {
                    let ts = *ts;
                    if ts > 0 && ts >= r.last_ts && !text.trim().is_empty() && text != "[Tin nhắn]"
                    {
                        let body: String = text.trim().chars().take(120).collect();
                        let formatted = if dir == "me" {
                            if body.starts_with("Bạn:") || body.starts_with("You:") {
                                body
                            } else {
                                format!("Bạn: {body}")
                            }
                        } else if is_group && !sender.trim().is_empty() {
                            let s = sender.trim();
                            if !body.starts_with(&format!("{s}:")) {
                                format!("{s}: {body}")
                            } else {
                                body
                            }
                        } else {
                            body
                        };
                        (formatted, ts)
                    } else {
                        (r.last_text, r.last_ts)
                    }
                } else {
                    (r.last_text, r.last_ts)
                };
                let (last_mine, last_sender) = sender_meta
                    .get(&r.id)
                    .cloned()
                    .unwrap_or((false, String::new()));

                json!({
                    "id": r.id,
                    "name": name,
                    "last": last,
                    "avatar": r.avatar,
                    "group": is_group,
                    "oa": is_oa,
                    "cloud": is_cloud,
                    "unread": r.unread,
                    "last_ts": last_ts,
                    "pinned": r.pinned,
                    "muted": r.muted || muted_set.contains(&r.id),
                    "hidden": r.hidden,
                    "archived": false,
                    "last_mine": last_mine,
                    "last_sender": last_sender,
                })
            })
            .collect();
        sort_thread_values(&mut out);
        out
    }
}

fn ok_json() -> Value {
    json!({ "ok": true })
}

fn err_json(err: impl Into<String>) -> Value {
    json!({ "ok": false, "error": err.into() })
}

pub fn strip_data_uri_prefix(raw: &str) -> String {
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix("data:image/") {
        if let Some((_, b64)) = rest.split_once(";base64,") {
            return b64.trim().to_string();
        }
    }
    trimmed.to_string()
}

fn json_str(v: Option<&Value>) -> String {
    match v {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        Some(Value::Bool(b)) => b.to_string(),
        _ => String::new(),
    }
}

fn json_i64(v: Option<&Value>) -> i64 {
    match v {
        Some(Value::Number(n)) => n.as_i64().unwrap_or(0),
        Some(Value::String(s)) => s.trim().parse::<i64>().unwrap_or(0),
        _ => 0,
    }
}

fn looks_like_raw_json(s: &str) -> bool {
    let t = s.trim();
    (t.starts_with('{') && t.ends_with('}')) || (t.starts_with('[') && t.ends_with(']'))
}

fn parse_pin_ids(v: &Value) -> Vec<String> {
    let mut out = Vec::new();
    for list in [
        v.get("conversations")
            .or_else(|| v.pointer("/data/conversations"))
            .or_else(|| v.get("data"))
            .and_then(|x| x.as_array()),
        v.get("otherTabConvs")
            .or_else(|| v.pointer("/data/otherTabConvs"))
            .and_then(|x| x.as_array()),
    ]
    .into_iter()
    .flatten()
    {
        for x in list {
            if let Some(s) = x.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                if !out.iter().any(|p| p == s) {
                    out.push(s.to_string());
                }
            }
        }
    }
    out
}

fn extract_id_list(v: &Value, keys: &[&str]) -> Vec<String> {
    let mut out = Vec::new();
    let collect_arr = |arr: &[Value], out: &mut Vec<String>| {
        for item in arr {
            if let Some(s) = item.as_str() {
                let s = s.trim_start_matches(['u', 'g']);
                if !s.is_empty() {
                    out.push(s.to_string());
                }
            } else if let Some(obj) = item.as_object() {
                for k in ["thread_id", "threadId", "id", "toid", "grid"] {
                    if let Some(s) = obj.get(k).and_then(|x| x.as_str()) {
                        let s = s.trim_start_matches(['u', 'g']);
                        if !s.is_empty() {
                            out.push(s.to_string());
                            break;
                        }
                    }
                }
            }
        }
    };
    if let Some(arr) = v.as_array() {
        collect_arr(arr, &mut out);
        return out;
    }
    for k in keys {
        if let Some(arr) = v.get(*k).and_then(|x| x.as_array()) {
            collect_arr(arr, &mut out);
        } else if let Some(arr) = v
            .pointer(&format!("/data/{k}"))
            .and_then(|x| x.as_array())
        {
            collect_arr(arr, &mut out);
        }
    }
    out
}

fn format_remote_thread(
    v: &Value,
    pin_ids: &[String],
    hidden_ids: &HashSet<String>,
    archived_ids: &HashSet<String>,
) -> Value {
    let id = json_str(v.get("id"));
    let group = v.get("group").and_then(|x| x.as_bool()).unwrap_or(false);
    let prefixed = if group {
        format!("g{id}")
    } else {
        format!("u{id}")
    };
    let pinned = v.get("pinned").and_then(|x| x.as_bool()).unwrap_or(false)
        || pin_ids.iter().any(|p| p == &id || p == &prefixed);
    let hidden = v.get("hidden").and_then(|x| x.as_bool()).unwrap_or(false)
        || hidden_ids.contains(&id);
    let archived = v.get("archived").and_then(|x| x.as_bool()).unwrap_or(false)
        || archived_ids.contains(&id);
    let avatar = {
        let a = json_str(v.get("avatar"));
        if a.is_empty() {
            json_str(v.get("avt"))
        } else {
            a
        }
    };

    json!({
        "id": id,
        "name": json_str(v.get("name")),
        "last": json_str(v.get("last")),
        "avatar": avatar,
        "group": group,
        "oa": v.get("oa").and_then(|x| x.as_bool()).unwrap_or(false),
        "cloud": v.get("cloud").and_then(|x| x.as_bool()).unwrap_or(false),
        "unread": v.get("unread").and_then(|x| x.as_i64()).unwrap_or(0),
        "last_ts": v.get("lastTs").and_then(|x| x.as_i64()).unwrap_or(0),
        "pinned": pinned,
        "muted": v.get("muted").and_then(|x| x.as_bool()).unwrap_or(false),
        "hidden": hidden,
        "archived": archived,
        "last_mine": v.get("lastMine").and_then(|x| x.as_bool()).unwrap_or(false),
        "last_sender": json_str(v.get("lastSender")),
    })
}

fn sort_thread_values(list: &mut [Value]) {
    list.sort_by(|a, b| {
        let pa = a.get("pinned").and_then(|x| x.as_bool()).unwrap_or(false);
        let pb = b.get("pinned").and_then(|x| x.as_bool()).unwrap_or(false);
        let ta = a.get("last_ts").and_then(|x| x.as_i64()).unwrap_or(0);
        let tb = b.get("last_ts").and_then(|x| x.as_i64()).unwrap_or(0);
        let na = a.get("name").and_then(|x| x.as_str()).unwrap_or("");
        let nb = b.get("name").and_then(|x| x.as_str()).unwrap_or("");
        pb.cmp(&pa).then_with(|| tb.cmp(&ta)).then_with(|| na.cmp(nb))
    });
}

pub fn format_message_value(v: &Value) -> Value {
    let from = json_str(v.get("from"));
    let from_me = from == "me" || v.get("mine").and_then(|x| x.as_bool()).unwrap_or(false);
    let msg_type = json_str(v.get("msg_type"));
    let raw_content = json_str(v.get("content"));
    let content_json: Value = serde_json::from_str(&raw_content).unwrap_or(Value::Null);

    let mut text = json_str(v.get("text"));
    if let Some(rtf) = zalo_app::rtf::parse_rtf_with_fallback(&raw_content, &text) {
        let plain = rtf
            .lines
            .iter()
            .map(|l| {
                l.runs
                    .iter()
                    .map(|r| r.text.as_str())
                    .collect::<Vec<_>>()
                    .join("")
            })
            .collect::<Vec<_>>()
            .join("\n");
        if !plain.trim().is_empty() {
            text = plain;
        }
    }

    let params_obj: Option<Value> = match content_json.get("params") {
        Some(Value::String(s)) => serde_json::from_str::<Value>(s).ok(),
        Some(o @ Value::Object(_)) => Some(o.clone()),
        _ => None,
    };
    let pick_http = |obj: Option<&Value>, key: &str| -> String {
        obj.and_then(|o| o.get(key))
            .and_then(|x| x.as_str())
            .map(str::trim)
            .filter(|s| s.starts_with("https://") || s.starts_with("http://"))
            .unwrap_or("")
            .to_string()
    };

    let mut photo_url = String::new();
    let mut photo_hd_url = String::new();
    let mut file_name = String::new();
    let mut file_size: i64 = 0;
    let mut file_url = String::new();
    let mut sticker_url = String::new();
    let mut voice_url = String::new();
    let mut voice_duration_ms: i64 = 0;
    let mut location_name = String::new();
    let mut location_url = String::new();
    let mut location_coords = String::new();
    let mut link_url = String::new();
    let mut link_title = String::new();
    let mut link_desc = String::new();
    let mut link_thumb = String::new();
    let mut call_label = String::new();
    let mut call_duration: i64 = 0;
    let mut call_is_video = false;
    let mut contact_name = String::new();
    let mut contact_phone = String::new();
    let mut contact_avatar = String::new();
    let mut contact_uid = String::new();

    let recalled = msg_type == "chat.undo" || msg_type == "recall";
    let is_system = !recalled
        && (msg_type.starts_with("event.")
            || msg_type.starts_with("group.")
            || msg_type == "chat.info"
            || msg_type == "system"
            || from == "system");

    let poll = parse_poll(&msg_type, &content_json);
    let mut kind = if recalled {
        "recalled"
    } else if is_system {
        "system"
    } else if !poll.is_null() {
        "poll"
    } else {
        "text"
    };

    if recalled {
        if text.trim().is_empty() {
            text = "Tin nhắn đã được thu hồi".to_string();
        }
    } else if msg_type == "chat.sticker" {
        let s = content_json.get("sticker").unwrap_or(&content_json);
        let id = json_i64(s.get("id").or_else(|| s.get("emoId")));
        if id > 0 {
            sticker_url = format!("https://zalo-api.zadn.vn/api/emoticon/sticker/webpc?eid={id}&size=130");
            kind = "sticker";
        }
        if text.trim() == "[Sticker]" {
            text.clear();
        }
    } else if matches!(
        msg_type.as_str(),
        "chat.photo" | "chat.doodle" | "chat.gif" | "chat.video.msg" | "chat.video" | "chat.video.live.msg"
    ) {
        let thumb = {
            let t = pick_http(Some(&content_json), "thumb");
            if !t.is_empty() {
                t
            } else {
                pick_http(params_obj.as_ref(), "thumb")
            }
        };
        let hd = [
            pick_http(Some(&content_json), "hdUrl"),
            pick_http(params_obj.as_ref(), "hd"),
            pick_http(Some(&content_json), "oriUrl"),
            pick_http(Some(&content_json), "rawUrl"),
            pick_http(Some(&content_json), "href"),
            pick_http(params_obj.as_ref(), "href"),
            pick_http(params_obj.as_ref(), "url"),
        ]
        .into_iter()
        .find(|s| !s.is_empty())
        .unwrap_or_default();

        photo_url = if !thumb.is_empty() { thumb } else { hd.clone() };
        photo_hd_url = if !hd.is_empty() { hd } else { photo_url.clone() };
        kind = if msg_type.starts_with("chat.video") {
            "video"
        } else {
            "photo"
        };
    } else if matches!(msg_type.as_str(), "share.file" | "chat.file") {
        file_name = json_str(content_json.get("title"));
        if file_name.is_empty() {
            file_name = text.clone();
        }
        file_size = params_obj
            .as_ref()
            .and_then(|p| p.get("fileSize").or_else(|| p.get("totalSize")))
            .and_then(|x| x.as_i64())
            .unwrap_or(0);
        file_url = [
            pick_http(Some(&content_json), "href"),
            pick_http(Some(&content_json), "url"),
            pick_http(params_obj.as_ref(), "href"),
            pick_http(params_obj.as_ref(), "fileUrl"),
            pick_http(params_obj.as_ref(), "url"),
        ]
        .into_iter()
        .find(|s| !s.is_empty())
        .unwrap_or_default();
        kind = "file";
    } else if matches!(msg_type.as_str(), "chat.voice" | "chat.voice.msg") {
        voice_url = [
            pick_http(params_obj.as_ref(), "m4a"),
            pick_http(Some(&content_json), "href"),
            pick_http(Some(&content_json), "voiceUrl"),
            pick_http(Some(&content_json), "url"),
            pick_http(params_obj.as_ref(), "href"),
            pick_http(params_obj.as_ref(), "voiceUrl"),
            pick_http(params_obj.as_ref(), "url"),
        ]
        .into_iter()
        .find(|s| !s.is_empty())
        .unwrap_or_default();
        voice_duration_ms = json_i64(content_json.get("duration"))
            .max(json_i64(content_json.get("length")))
            .max(json_i64(params_obj.as_ref().and_then(|p| p.get("duration"))))
            .max(json_i64(params_obj.as_ref().and_then(|p| p.get("length"))));
        kind = "voice";
    } else if matches!(msg_type.as_str(), "chat.location" | "chat.location.new") {
        let lat = params_obj
            .as_ref()
            .and_then(|p| p.get("latitude"))
            .or_else(|| content_json.get("latitude"))
            .and_then(|x| x.as_f64().or_else(|| x.as_str()?.trim().parse().ok()));
        let lng = params_obj
            .as_ref()
            .and_then(|p| p.get("longitude"))
            .or_else(|| content_json.get("longitude"))
            .and_then(|x| x.as_f64().or_else(|| x.as_str()?.trim().parse().ok()));
        if let (Some(la), Some(lo)) = (lat, lng) {
            if la.abs() <= 90.0 && lo.abs() <= 180.0 {
                location_url = format!("https://www.google.com/maps/search/?api=1&query={la:.6},{lo:.6}");
                location_coords = format!("{la:.5}, {lo:.5}");
            }
        }
        location_name = [
            json_str(content_json.get("address")),
            json_str(content_json.get("description")),
            json_str(content_json.get("title")),
            text.clone(),
        ]
        .into_iter()
        .find(|s| !s.trim().is_empty() && s.trim() != "[Vị trí]" && !looks_like_raw_json(s))
        .unwrap_or_else(|| "Vị trí được chia sẻ".to_string());
        kind = "location";
    } else if matches!(
        msg_type.as_str(),
        "chat.recommended" | "chat.link" | "chat.contact" | "chat.vcard"
    ) {
        let action = json_str(content_json.get("action"));
        let action_low = action.to_ascii_lowercase();
        let raw_title = json_str(content_json.get("title"));
        let is_call_msg = action_low.contains("call")
            || raw_title.eq_ignore_ascii_case("sendBubbleMessage")
            || raw_title.eq_ignore_ascii_case("sendGroupCallMessage")
            || params_obj.as_ref().is_some_and(|p| {
                p.get("calltype").is_some()
                    || p.get("callType").is_some()
                    || p.get("callId").is_some()
                    || p.get("call_id").is_some()
            });
        if is_call_msg {
            let ct = params_obj
                .as_ref()
                .map(|p| json_i64(p.get("calltype").or_else(|| p.get("callType")).or_else(|| p.get("type"))))
                .unwrap_or(0);
            call_is_video = matches!(ct, 1 | 3 | 6);
            call_duration = params_obj
                .as_ref()
                .map(|p| json_i64(p.get("duration")))
                .unwrap_or(0);
            call_label = if call_is_video {
                "Cuộc gọi video".to_string()
            } else {
                "Cuộc gọi thoại".to_string()
            };
            kind = "call";
        } else if action.eq_ignore_ascii_case("recommened.user")
            || action.eq_ignore_ascii_case("recommend.user")
            || msg_type == "chat.contact"
            || msg_type == "chat.vcard"
        {
            let desc_raw = json_str(content_json.get("description"));
            let desc_v: Value = serde_json::from_str(&desc_raw).unwrap_or(Value::Null);
            contact_name = if raw_title.is_empty() || looks_like_raw_json(&raw_title) {
                "Danh thiếp".to_string()
            } else {
                raw_title
            };
            contact_phone = {
                let p = json_str(desc_v.get("phone"));
                if !p.is_empty() {
                    p
                } else {
                    json_str(params_obj.as_ref().and_then(|o| o.get("phone")))
                }
            };
            contact_avatar = pick_http(Some(&content_json), "thumb");
            contact_uid = json_str(desc_v.get("uid").or_else(|| desc_v.get("gUid")));
            if contact_uid.is_empty() || contact_uid == "0" {
                contact_uid = json_str(params_obj.as_ref().and_then(|o| o.get("uid").or_else(|| o.get("gUid"))));
            }
            kind = "contact";
        } else {
            link_url = pick_http(Some(&content_json), "href");
            link_thumb = pick_http(Some(&content_json), "thumb");
            let media_title = json_str(params_obj.as_ref().and_then(|o| o.get("mediaTitle")));
            link_title = if !media_title.is_empty() {
                media_title
            } else if !looks_like_raw_json(&raw_title) {
                raw_title
            } else {
                link_url.clone()
            };
            let d = json_str(content_json.get("description"));
            if !looks_like_raw_json(&d) {
                link_desc = d;
            }
            if !link_url.is_empty() || !link_title.is_empty() {
                kind = "link";
            }
        }
    }

    // Try rich model for OA/ZInstant/actionlist or complex messages when kind is still "text".
    let mut rich_val = Value::Null;
    if kind == "text" {
        if let Some(rich) = rich_from_content(&msg_type, &raw_content) {
            if rich.renderable() {
                let mut rows = Vec::new();
                let mut buttons = Vec::new();
                let mut body_parts = Vec::new();
                for block in &rich.blocks {
                    match block {
                        RichBlock::Heading(h) => {
                            let p = h.plain();
                            if !p.is_empty() {
                                body_parts.push(p);
                            }
                        }
                        RichBlock::Paragraph(p) => {
                            let s = p.plain();
                            if !s.is_empty() {
                                body_parts.push(s);
                            }
                        }
                        RichBlock::List(items) => {
                            for item in items {
                                let s = item.plain();
                                if !s.is_empty() {
                                    body_parts.push(format!("• {s}"));
                                }
                            }
                        }
                        RichBlock::Table(pairs) => {
                            for (k, val) in pairs {
                                rows.push(json!({ "k": k, "v": val }));
                            }
                        }
                        RichBlock::Button { label, url, .. } => {
                            if !label.trim().is_empty() {
                                buttons.push(json!({ "label": label, "url": url }));
                            }
                        }
                        RichBlock::Image { .. } => {}
                    }
                }
                for l in &rich.links {
                    if !l.label.trim().is_empty() && !l.url.trim().is_empty() {
                        buttons.push(json!({ "label": l.label, "url": l.url }));
                    }
                }
                if (!rich.title.is_empty() || !rich.banner.is_empty() || !rows.is_empty() || !buttons.is_empty())
                    && msg_type != "chat.text"
                {
                    kind = "rich";
                    rich_val = json!({
                        "title": rich.title,
                        "subtitle": if !rich.subtitle.is_empty() { rich.subtitle } else { body_parts.join("\n") },
                        "banner": rich.banner,
                        "rows": rows,
                        "buttons": buttons,
                    });
                }
            }
        }
    }

    let quote = content_json.get("quote").and_then(|q| {
        let msg = json_str(q.get("msg"));
        let author = json_str(q.get("fromD"));
        if msg.is_empty() && author.is_empty() {
            None
        } else {
            Some(json!({ "author": author, "msg": msg }))
        }
    });

    let mut react_counts: HashMap<String, usize> = HashMap::new();
    if let Some(arr) = v.get("reactions").and_then(|x| x.as_array()) {
        for r in arr {
            let icon = json_str(r.get("icon").or_else(|| r.get("rIcon")));
            if !icon.is_empty() {
                *react_counts.entry(icon).or_insert(0) += 1;
            }
        }
    }
    let reactions: Vec<Value> = react_counts
        .into_iter()
        .map(|(icon, count)| json!({ "icon": icon, "count": count }))
        .collect();

    json!({
        "msg_id": json_str(v.get("msgId").or_else(|| v.get("msg_id"))),
        "cli_id": json_str(v.get("cliMsgId").or_else(|| v.get("cli_id"))),
        "from_me": from_me,
        "sender": json_str(v.get("sender")),
        "sender_uid": json_str(v.get("senderUid").or_else(|| v.get("sender_uid"))),
        "text": text,
        "ts": v.get("ts").and_then(|x| x.as_i64()).unwrap_or(0),
        "msg_type": msg_type,
        "kind": kind,
        "is_system": is_system,
        "recalled": recalled,
        "photo_url": photo_url,
        "photo_hd_url": photo_hd_url,
        "sticker_url": sticker_url,
        "voice_url": voice_url,
        "voice_duration_ms": voice_duration_ms,
        "location_name": location_name,
        "location_url": location_url,
        "location_coords": location_coords,
        "link_url": link_url,
        "link_title": link_title,
        "link_desc": link_desc,
        "link_thumb": link_thumb,
        "call_label": call_label,
        "call_duration": call_duration,
        "call_is_video": call_is_video,
        "contact_name": contact_name,
        "contact_phone": contact_phone,
        "contact_avatar": contact_avatar,
        "contact_uid": contact_uid,
        "rich": rich_val,
        "file_name": file_name,
        "file_size": file_size,
        "file_url": file_url,
        "quote": quote,
        "reactions": reactions,
        "poll": poll,
    })
}

fn parse_poll(msg_type: &str, c: &Value) -> Value {
    if !msg_type.contains("poll") {
        return Value::Null;
    }
    let p = c.get("params").and_then(|x| {
        if let Some(s) = x.as_str() {
            serde_json::from_str::<Value>(s).ok()
        } else {
            Some(x.clone())
        }
    });
    let obj = p.as_ref().unwrap_or(c);
    let Some(poll_id) = obj
        .get("poll_id")
        .or_else(|| obj.get("pollId"))
        .and_then(|x| x.as_i64())
    else {
        return Value::Null;
    };
    let question = json_str(obj.get("question"));
    let mut options = Vec::new();
    if let Some(arr) = obj.get("options").and_then(|x| x.as_array()) {
        for o in arr {
            let id = o
                .get("option_id")
                .or_else(|| o.get("id"))
                .and_then(|x| x.as_i64())
                .unwrap_or(0);
            let title = json_str(o.get("content").or_else(|| o.get("title")));
            let votes = o.get("total_vote").and_then(|x| x.as_i64()).unwrap_or(0);
            let voted = o.get("voted").and_then(|x| x.as_bool()).unwrap_or(false);
            if id != 0 && !title.is_empty() {
                options.push(json!({
                    "id": id,
                    "title": title,
                    "votes": votes,
                    "voted": voted,
                }));
            }
        }
    }
    json!({
        "poll_id": poll_id,
        "question": question,
        "options": options,
    })
}
