//! Rust-side business-logic bridge over `zalo-app` for Android JNI callers.

use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::Arc;

use serde_json::{json, Value};
use tokio::sync::mpsc::unbounded_channel;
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
                .worker_threads(3)
                .max_blocking_threads(8)
                .thread_keep_alive(std::time::Duration::from_secs(20))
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
                Ok(_) => {
                    let items = self
                        .core
                        .history_local(thread_id, None, None, 50)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": true, "messages": items })
                }
                Err(e) => err_json(e),
            }
        })
    }

    pub fn send_file(&self, thread_id: &str, path: &str) -> Value {
        self.rt.block_on(async {
            match self.core.send_file(thread_id, path).await {
                Ok(_) => {
                    let items = self
                        .core
                        .history_local(thread_id, None, None, 50)
                        .map(|v| v.iter().map(format_message_value).collect::<Vec<_>>())
                        .unwrap_or_default();
                    json!({ "ok": true, "messages": items })
                }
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
                        .history_local(thread_id, None, None, 50)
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
                        .history_local(thread_id, None, None, 50)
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
                        .history_local(thread_id, None, None, 50)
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

    pub fn set_pin_conversation(&self, thread_id: &str, pinned: bool) -> Value {
        self.rt.block_on(async {
            match self.core.set_pin_conversation(thread_id, pinned).await {
                Ok(_) => ok_json(),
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

    pub fn call_invite(&self, peer_uid: &str, peer_name: &str, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                match zalo_app::group_engine::start(
                    &self.core,
                    peer_uid,
                    peer_name,
                    "",
                    false,
                    &[],
                )
                .await
                {
                    Ok(_) => ok_json(),
                    Err(e) => err_json(e),
                }
            } else {
                match zalo_app::call_engine::invite(&self.core, peer_uid, false) {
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

    pub fn call_decline(&self, call_id: &str, is_group: bool) -> Value {
        self.rt.block_on(async {
            if is_group {
                let _ = zalo_app::group_engine::decline(&self.core, call_id).await;
            } else if let Ok(id) = call_id.parse::<u64>() {
                zalo_app::call_engine::decline(&self.core, id);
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
                    } else if let Some(n) = obj.get(k).and_then(|x| x.as_i64()) {
                        out.push(n.to_string());
                        break;
                    }
                }
            }
        }
    };
    for k in keys {
        if let Some(arr) = v.get(*k).and_then(|x| x.as_array()) {
            collect_arr(arr, &mut out);
        }
        if let Some(arr) = v.pointer(&format!("/data/{k}")).and_then(|x| x.as_array()) {
            collect_arr(arr, &mut out);
        }
    }
    if let Some(arr) = v.as_array() {
        collect_arr(arr, &mut out);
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
    let prefix = if group { "g" } else { "u" };
    let prefixed = format!("{prefix}{id}");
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

    if matches!(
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

    let poll = parse_poll(&msg_type, &content_json);
    let recalled = msg_type == "chat.undo" || msg_type == "recall";
    if recalled && text.trim().is_empty() {
        text = "Tin nhắn đã được thu hồi".to_string();
    }

    json!({
        "msg_id": json_str(v.get("msgId").or_else(|| v.get("msg_id"))),
        "cli_id": json_str(v.get("cliMsgId").or_else(|| v.get("cli_id"))),
        "from_me": from_me,
        "sender": json_str(v.get("sender")),
        "sender_uid": json_str(v.get("senderUid").or_else(|| v.get("sender_uid"))),
        "text": text,
        "ts": v.get("ts").and_then(|x| x.as_i64()).unwrap_or(0),
        "msg_type": msg_type,
        "recalled": recalled,
        "photo_url": photo_url,
        "photo_hd_url": photo_hd_url,
        "file_name": file_name,
        "file_size": file_size,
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
