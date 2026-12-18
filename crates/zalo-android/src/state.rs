//! Application state, flat UI data models, bounded texture cache, and Tokio bridge to `zalo-app`.

use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;
use std::sync::Arc;

use base64::Engine as _;
use serde_json::{json, Value};
use tokio::sync::mpsc::{unbounded_channel, UnboundedReceiver, UnboundedSender};
use zalo_app::AppCore;

use crate::theme::{RoundInsetPref, WatchModePref};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum Screen {
    #[default]
    Booting,
    Login,
    Main,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum MainTab {
    #[default]
    Chats,
    Contacts,
    Settings,
}

#[derive(Clone, Debug, Default)]
pub struct ThreadItem {
    pub id: String,
    pub name: String,
    pub last: String,
    pub avatar: String,
    pub group: bool,
    pub oa: bool,
    pub cloud: bool,
    pub unread: i64,
    pub last_ts: i64,
    pub pinned: bool,
    pub muted: bool,
    pub hidden: bool,
    pub last_mine: bool,
    pub last_sender: String,
}

#[derive(Clone, Debug, Default)]
pub struct ReactionBadge {
    pub icon: String,
    pub count: usize,
}

#[derive(Clone, Debug, Default)]
pub struct QuotePreview {
    pub author: String,
    pub msg: String,
}

#[derive(Clone, Debug, Default)]
pub struct MessageItem {
    pub msg_id: String,
    pub cli_id: String,
    pub from_me: bool,
    pub sender: String,
    pub sender_uid: String,
    pub text: String,
    pub ts: i64,
    pub msg_type: String,
    pub recalled: bool,
    pub photo_url: String,
    pub file_name: String,
    pub quote: Option<QuotePreview>,
    pub reactions: Vec<ReactionBadge>,
    pub poll_id: Option<i64>,
    pub poll_question: String,
    pub poll_options: Vec<(i64, String, i64, bool)>,
}

#[derive(Clone, Debug, Default)]
pub struct FriendItem {
    pub uid: String,
    pub name: String,
    pub avatar: String,
    pub online: bool,
}

#[derive(Clone, Debug, Default)]
pub struct CallOverlay {
    pub active: bool,
    pub is_group: bool,
    pub incoming: bool,
    pub call_id: String,
    pub peer_id: String,
    pub peer_name: String,
    pub status: String,
    pub video: bool,
    pub muted: bool,
    pub speaker_off: bool,
}

#[derive(Clone, Debug, Default)]
pub struct QrState {
    pub status_text: String,
    pub scanned_name: String,
    pub qr_png_bytes: Option<Vec<u8>>,
    pub error: Option<String>,
    pub loading: bool,
}

pub enum UiUpdate {
    SessionRestored {
        logged_in: bool,
        uid: String,
    },
    MeProfile {
        uid: String,
        name: String,
        avatar: String,
        phone: String,
    },
    QrStatus(Value),
    QrError(String),
    QrDone {
        uid: String,
    },
    SessionExpired,
    LoggedOut,
    ThreadsLoaded(Vec<ThreadItem>),
    HistoryLoaded {
        thread_id: String,
        append_older: bool,
        items: Vec<MessageItem>,
    },
    FriendsLoaded(Vec<FriendItem>),
    SyncProgress {
        running: bool,
        status: String,
        messages: u64,
    },
    ChatEvent(Value),
    CallState(Value),
    GroupCallState(Value),
    PhotoDecoded {
        url: String,
        width: usize,
        height: usize,
        rgba: Vec<u8>,
    },
    Toast(String),
    Error(String),
}

pub struct TextureCache {
    entries: HashMap<String, egui::TextureHandle>,
    order: VecDeque<String>,
    pending: HashMap<String, bool>,
}

impl TextureCache {
    pub fn new() -> Self {
        Self {
            entries: HashMap::new(),
            order: VecDeque::new(),
            pending: HashMap::new(),
        }
    }

    pub fn get(&self, key: &str) -> Option<&egui::TextureHandle> {
        self.entries.get(key)
    }

    pub fn is_pending(&self, key: &str) -> bool {
        self.pending.contains_key(key)
    }

    pub fn mark_pending(&mut self, key: &str) {
        self.pending.insert(key.to_string(), true);
    }

    pub fn clear_pending(&mut self, key: &str) {
        self.pending.remove(key);
    }

    pub fn insert(
        &mut self,
        ctx: &egui::Context,
        key: String,
        width: usize,
        height: usize,
        rgba: Vec<u8>,
        max_entries: usize,
    ) {
        self.pending.remove(&key);
        let img = egui::ColorImage::from_rgba_unmultiplied([width, height], &rgba);
        let tex = ctx.load_texture(format!("img:{key}"), img, egui::TextureOptions::LINEAR);
        if !self.entries.contains_key(&key) {
            self.order.push_back(key.clone());
        }
        self.entries.insert(key, tex);
        while self.order.len() > max_entries.max(8) {
            if let Some(oldest) = self.order.pop_front() {
                self.entries.remove(&oldest);
            }
        }
    }

    pub fn clear(&mut self) {
        self.entries.clear();
        self.order.clear();
        self.pending.clear();
    }
}

pub struct AndroidAppState {
    pub rt: Arc<tokio::runtime::Runtime>,
    pub core: Arc<AppCore>,
    pub tx: UnboundedSender<UiUpdate>,
    pub rx: UnboundedReceiver<UiUpdate>,
    pub ctx: egui::Context,

    pub screen: Screen,
    pub active_tab: MainTab,
    pub dark_mode: bool,
    pub watch_pref: WatchModePref,
    pub round_pref: RoundInsetPref,

    pub me_uid: String,
    pub me_name: String,
    pub me_phone: String,

    pub qr: QrState,
    pub qr_texture: Option<egui::TextureHandle>,

    pub threads: Vec<ThreadItem>,
    pub thread_filter: String,
    pub threads_loading: bool,

    pub selected_thread: Option<String>,
    pub messages: Vec<MessageItem>,
    pub messages_loading: bool,
    pub composer_text: String,
    pub reply_to: Option<MessageItem>,
    pub action_msg: Option<MessageItem>,
    pub show_hidden: bool,

    pub friends: Vec<FriendItem>,
    pub friends_filter: String,
    pub friends_loading: bool,

    pub call: Option<CallOverlay>,
    pub sync_running: bool,
    pub sync_status: String,
    pub sync_messages: u64,

    pub textures: TextureCache,
    pub toast: Option<(String, std::time::Instant)>,
}

impl AndroidAppState {
    pub fn new(data_dir: PathBuf, ctx: egui::Context) -> Result<Self, String> {
        let rt = Arc::new(
            tokio::runtime::Builder::new_multi_thread()
                .worker_threads(2)
                .max_blocking_threads(6)
                .thread_keep_alive(std::time::Duration::from_secs(15))
                .enable_all()
                .build()
                .map_err(|e| format!("tokio runtime: {e}"))?,
        );

        let (core_tx, mut core_rx) = unbounded_channel::<(String, Value)>();
        let core = Arc::new(AppCore::new(data_dir, core_tx)?);
        let (tx, rx) = unbounded_channel::<UiUpdate>();

        // Forward AppCore events to UI update queue and wake the egui loop only on demand.
        let tx_ev = tx.clone();
        let ctx_ev = ctx.clone();
        rt.spawn(async move {
            while let Some((event, payload)) = core_rx.recv().await {
                let mapped = match event.as_str() {
                    "qr-status" => Some(UiUpdate::QrStatus(payload)),
                    "qr-done" => {
                        let uid = payload
                            .get("uid")
                            .and_then(|x| x.as_str())
                            .unwrap_or("")
                            .to_string();
                        Some(UiUpdate::QrDone { uid })
                    }
                    "session-expired" => Some(UiUpdate::SessionExpired),
                    "logged-out" | "data-wiped" => Some(UiUpdate::LoggedOut),
                    "chat-event" => Some(UiUpdate::ChatEvent(payload)),
                    "call-state" => Some(UiUpdate::CallState(payload)),
                    "group-call-state" => Some(UiUpdate::GroupCallState(payload)),
                    "sync-progress" => {
                        let running = payload
                            .get("running")
                            .and_then(|x| x.as_bool())
                            .unwrap_or(false);
                        let status = payload
                            .get("status")
                            .and_then(|x| x.as_str())
                            .unwrap_or("")
                            .to_string();
                        let messages = payload
                            .get("messages")
                            .and_then(|x| x.as_u64())
                            .unwrap_or(0);
                        Some(UiUpdate::SyncProgress {
                            running,
                            status,
                            messages,
                        })
                    }
                    "friends-changed" => None,
                    _ => None,
                };
                if let Some(upd) = mapped {
                    let _ = tx_ev.send(upd);
                    ctx_ev.request_repaint();
                }
            }
        });

        let mut app = Self {
            rt,
            core,
            tx,
            rx,
            ctx,
            screen: Screen::Booting,
            active_tab: MainTab::Chats,
            dark_mode: true,
            watch_pref: WatchModePref::Auto,
            round_pref: RoundInsetPref::Auto,
            me_uid: String::new(),
            me_name: String::new(),
            me_phone: String::new(),
            qr: QrState::default(),
            qr_texture: None,
            threads: Vec::new(),
            thread_filter: String::new(),
            threads_loading: false,
            selected_thread: None,
            messages: Vec::new(),
            messages_loading: false,
            composer_text: String::new(),
            reply_to: None,
            action_msg: None,
            show_hidden: false,
            friends: Vec::new(),
            friends_filter: String::new(),
            friends_loading: false,
            call: None,
            sync_running: false,
            sync_status: String::new(),
            sync_messages: 0,
            textures: TextureCache::new(),
            toast: None,
        };

        app.spawn_restore();
        Ok(app)
    }

    pub fn notify(&self, upd: UiUpdate) {
        let _ = self.tx.send(upd);
        self.ctx.request_repaint();
    }

    pub fn spawn_restore(&self) {
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            let st = core.session_status().await;
            let logged_in = st.get("logged_in").and_then(|x| x.as_bool()).unwrap_or(false);
            let uid = st
                .get("uid")
                .and_then(|x| x.as_str())
                .unwrap_or("")
                .to_string();
            let _ = tx.send(UiUpdate::SessionRestored { logged_in, uid });
            ctx.request_repaint();
        });
    }

    pub fn spawn_qr_start(&mut self) {
        self.qr.loading = true;
        self.qr.error = None;
        self.qr.status_text = "Đang lấy mã QR...".to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.qr_start().await {
                Ok(v) => {
                    if let Some(img) = v.get("qr_image").and_then(|x| x.as_str()) {
                        let _ = tx.send(UiUpdate::QrStatus(json!({
                            "state": "waiting",
                            "qr_image": img,
                        })));
                    }
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::QrError(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_load_me(&self) {
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Ok(v) = core.own_profile().await {
                let uid = json_str(v.get("uid"));
                let name = json_str(v.get("name"));
                let avatar = json_str(v.get("avatar"));
                let phone = json_str(v.get("phone"));
                let _ = tx.send(UiUpdate::MeProfile {
                    uid,
                    name,
                    avatar,
                    phone,
                });
                ctx.request_repaint();
            }
        });
    }

    pub fn load_threads_local_now(&mut self) {
        let rows = self.core.db.conversations();
        if rows.is_empty() {
            return;
        }
        let names = self.core.db.user_names();
        let mut items: Vec<ThreadItem> = rows
            .into_iter()
            .filter(|r| !r.id.trim().is_empty() && r.id != "0")
            .map(|r| {
                let name = if !r.name.trim().is_empty() {
                    r.name
                } else if let Some(n) = names.get(&r.id).filter(|s| !s.trim().is_empty()) {
                    n.clone()
                } else if r.conv_type == "cloud" {
                    "Cloud của tôi".to_string()
                } else {
                    r.id.clone()
                };
                ThreadItem {
                    id: r.id,
                    name,
                    last: r.last_text,
                    avatar: r.avatar,
                    group: r.conv_type == "group",
                    oa: r.conv_type == "oa",
                    cloud: r.conv_type == "cloud",
                    unread: r.unread,
                    last_ts: r.last_ts,
                    pinned: r.pinned,
                    muted: r.muted,
                    hidden: r.hidden,
                    last_mine: false,
                    last_sender: String::new(),
                }
            })
            .collect();
        sort_threads(&mut items);
        self.threads = items;
    }

    pub fn spawn_refresh_threads(&mut self) {
        self.threads_loading = true;
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.threads().await {
                Ok(raw) => {
                    let mut items: Vec<ThreadItem> = raw.iter().map(parse_thread_value).collect();
                    sort_threads(&mut items);
                    let _ = tx.send(UiUpdate::ThreadsLoaded(items));
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn open_thread(&mut self, thread_id: &str) {
        self.selected_thread = Some(thread_id.to_string());
        self.action_msg = None;
        self.reply_to = None;
        self.core.mark_thread_read(thread_id);
        for t in &mut self.threads {
            if t.id == thread_id {
                t.unread = 0;
            }
        }
        // Instant local load from SQLCipher.
        if let Ok(vals) = self.core.history_local(thread_id, None, None, 40) {
            self.messages = vals.iter().map(parse_message_value).collect();
        } else {
            self.messages.clear();
        }
        self.messages_loading = true;

        let tid = thread_id.to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Ok(vals) = core.history(&tid, None, None, 40).await {
                let items: Vec<MessageItem> = vals.iter().map(parse_message_value).collect();
                let _ = tx.send(UiUpdate::HistoryLoaded {
                    thread_id: tid.clone(),
                    append_older: false,
                    items,
                });
                if let Some(last_id) = core.latest_msg_id(&tid) {
                    let _ = core.mark_seen(&tid, &[last_id]).await;
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_load_older(&mut self) {
        let Some(tid) = self.selected_thread.clone() else {
            return;
        };
        let Some(oldest_ts) = self.messages.first().map(|m| m.ts).filter(|ts| *ts > 0) else {
            return;
        };
        self.messages_loading = true;
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.history(&tid, Some(oldest_ts), None, 40).await {
                Ok(vals) => {
                    let items: Vec<MessageItem> = vals.iter().map(parse_message_value).collect();
                    let _ = tx.send(UiUpdate::HistoryLoaded {
                        thread_id: tid,
                        append_older: true,
                        items,
                    });
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_send_text(&mut self, override_text: Option<String>) {
        let Some(tid) = self.selected_thread.clone() else {
            return;
        };
        let text = override_text.unwrap_or_else(|| std::mem::take(&mut self.composer_text));
        let trimmed = text.trim().to_string();
        if trimmed.is_empty() {
            return;
        }
        let quote = self.reply_to.take().map(|q| {
            json!({
                "ownerId": q.sender_uid,
                "cliMsgId": q.cli_id,
                "globalMsgId": q.msg_id,
                "msg": q.text,
                "ts": q.ts,
                "fromD": q.sender,
            })
        });
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.send_text_with(&tid, &trimmed, quote, None).await {
                Ok(_) => {
                    if let Ok(vals) = core.history_local(&tid, None, None, 40) {
                        let items: Vec<MessageItem> =
                            vals.iter().map(parse_message_value).collect();
                        let _ = tx.send(UiUpdate::HistoryLoaded {
                            thread_id: tid,
                            append_older: false,
                            items,
                        });
                    }
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_react(&self, thread_id: &str, msg: &MessageItem, emoji: &str) {
        let tid = thread_id.to_string();
        let msg_id = msg.msg_id.clone();
        let cli_id = msg.cli_id.clone();
        let emoji = emoji.to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Err(e) = core.send_reaction(&tid, &msg_id, &cli_id, &emoji).await {
                let _ = tx.send(UiUpdate::Error(e));
            } else if let Ok(vals) = core.history_local(&tid, None, None, 40) {
                let items: Vec<MessageItem> = vals.iter().map(parse_message_value).collect();
                let _ = tx.send(UiUpdate::HistoryLoaded {
                    thread_id: tid,
                    append_older: false,
                    items,
                });
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_recall(&self, thread_id: &str, msg: &MessageItem) {
        let tid = thread_id.to_string();
        let msg_id = msg.msg_id.clone();
        let cli_id = msg.cli_id.clone();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Err(e) = core.recall_message(&tid, &msg_id, &cli_id).await {
                let _ = tx.send(UiUpdate::Error(e));
            } else if let Ok(vals) = core.history_local(&tid, None, None, 40) {
                let items: Vec<MessageItem> = vals.iter().map(parse_message_value).collect();
                let _ = tx.send(UiUpdate::HistoryLoaded {
                    thread_id: tid,
                    append_older: false,
                    items,
                });
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_delete_for_me(&self, thread_id: &str, msg: &MessageItem) {
        let tid = thread_id.to_string();
        let msg_id = msg.msg_id.clone();
        let cli_id = msg.cli_id.clone();
        let uid_from = msg.sender_uid.clone();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Err(e) = core
                .delete_message(&tid, &msg_id, &cli_id, &uid_from, true)
                .await
            {
                let _ = tx.send(UiUpdate::Error(e));
            } else if let Ok(vals) = core.history_local(&tid, None, None, 40) {
                let items: Vec<MessageItem> = vals.iter().map(parse_message_value).collect();
                let _ = tx.send(UiUpdate::HistoryLoaded {
                    thread_id: tid,
                    append_older: false,
                    items,
                });
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_vote_poll(&self, thread_id: &str, poll_id: i64, option_id: i64) {
        let tid = thread_id.to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.poll_vote(poll_id, &[option_id]).await {
                Ok(_) => {
                    let _ = tx.send(UiUpdate::Toast("Đã bình chọn".into()));
                    if let Ok(vals) = core.history(&tid, None, None, 40).await {
                        let items: Vec<MessageItem> =
                            vals.iter().map(parse_message_value).collect();
                        let _ = tx.send(UiUpdate::HistoryLoaded {
                            thread_id: tid,
                            append_older: false,
                            items,
                        });
                    }
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_load_friends(&mut self, force: bool) {
        self.friends_loading = true;
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            match core.friends_list_refresh(force).await {
                Ok(rows) => {
                    let items: Vec<FriendItem> = rows
                        .into_iter()
                        .map(|v| FriendItem {
                            uid: json_str(v.get("uid")),
                            name: json_str(v.get("name")),
                            avatar: json_str(v.get("avatar")),
                            online: v.get("online").and_then(|x| x.as_bool()).unwrap_or(false),
                        })
                        .filter(|f| !f.uid.is_empty())
                        .collect();
                    let _ = tx.send(UiUpdate::FriendsLoaded(items));
                }
                Err(e) => {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_photo_decode(&mut self, url: &str, max_px: u32) {
        if url.is_empty() || self.textures.get(url).is_some() || self.textures.is_pending(url) {
            return;
        }
        self.textures.mark_pending(url);
        let url_owned = url.to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Ok(bytes) = core.photo_raw(&url_owned).await {
                let decoded = tokio::task::spawn_blocking(move || {
                    let img = image::load_from_memory(&bytes).ok()?;
                    let thumb = if img.width() > max_px || img.height() > max_px {
                        img.thumbnail(max_px, max_px)
                    } else {
                        img
                    };
                    let rgba = thumb.to_rgba8();
                    let w = rgba.width() as usize;
                    let h = rgba.height() as usize;
                    Some((w, h, rgba.into_raw()))
                })
                .await
                .ok()
                .flatten();
                if let Some((width, height, rgba)) = decoded {
                    let _ = tx.send(UiUpdate::PhotoDecoded {
                        url: url_owned,
                        width,
                        height,
                        rgba,
                    });
                    ctx.request_repaint();
                }
            }
        });
    }

    pub fn spawn_call_invite(&self, peer_uid: &str, peer_name: &str, is_group: bool) {
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        let pid = peer_uid.to_string();
        let pname = peer_name.to_string();
        self.rt.spawn(async move {
            if is_group {
                let res = zalo_app::group_engine::start(&core, &pid, &pname, "", false, &[]).await;
                if let Err(e) = res {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            } else if let Err(e) = zalo_app::call_engine::invite(&core, &pid, false) {
                let _ = tx.send(UiUpdate::Error(e));
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_call_accept(&self, call: &CallOverlay) {
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        let is_group = call.is_group;
        let cid = call.call_id.clone();
        self.rt.spawn(async move {
            if is_group {
                if let Err(e) = zalo_app::group_engine::accept(&core, &cid).await {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            } else if let Ok(num_id) = cid.parse::<u64>() {
                if let Err(e) = zalo_app::call_engine::accept(&core, num_id) {
                    let _ = tx.send(UiUpdate::Error(e));
                }
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_call_decline(&self, call: &CallOverlay) {
        let core = Arc::clone(&self.core);
        let ctx = self.ctx.clone();
        let is_group = call.is_group;
        let cid = call.call_id.clone();
        self.rt.spawn(async move {
            if is_group {
                let _ = zalo_app::group_engine::decline(&core, &cid).await;
            } else if let Ok(num_id) = cid.parse::<u64>() {
                zalo_app::call_engine::decline(&core, num_id);
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_call_hangup(&self, call: &CallOverlay) {
        let core = Arc::clone(&self.core);
        let ctx = self.ctx.clone();
        let is_group = call.is_group;
        self.rt.spawn(async move {
            if is_group {
                let _ = zalo_app::group_engine::hangup(&core).await;
            } else {
                zalo_app::call_engine::hangup(&core);
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_call_mute(&mut self, muted: bool) {
        let Some(call) = self.call.as_mut() else {
            return;
        };
        call.muted = muted;
        let is_group = call.is_group;
        let cid = call.call_id.clone();
        let core = Arc::clone(&self.core);
        self.rt.spawn(async move {
            if is_group {
                let _ = zalo_app::group_engine::set_muted(&core, muted).await;
            } else if let Ok(num_id) = cid.parse::<u64>() {
                zalo_app::call_engine::mute(&core, num_id, muted);
            }
        });
    }

    pub fn spawn_call_speaker(&mut self, speaker_off: bool) {
        let Some(call) = self.call.as_mut() else {
            return;
        };
        call.speaker_off = speaker_off;
        let is_group = call.is_group;
        let core = Arc::clone(&self.core);
        self.rt.spawn(async move {
            if is_group {
                let _ = zalo_app::group_engine::set_speaker_off(&core, speaker_off).await;
            } else {
                zalo_app::call_engine::set_speaker_off(&core, speaker_off);
            }
        });
    }

    pub fn spawn_sync(&mut self, full: bool) {
        self.sync_running = true;
        self.sync_status = "Đang bắt đầu đồng bộ...".to_string();
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            let res = if full {
                zalo_app::sync::start_full(&core).await
            } else {
                zalo_app::sync::start(&core).await
            };
            if let Err(e) = res {
                let _ = tx.send(UiUpdate::Error(e));
            }
            ctx.request_repaint();
        });
    }

    pub fn spawn_sync_cancel(&self) {
        let core = Arc::clone(&self.core);
        self.rt.spawn(async move {
            let _ = zalo_app::sync::cancel(&core).await;
        });
    }

    pub fn spawn_logout(&mut self, wipe: bool) {
        let core = Arc::clone(&self.core);
        let tx = self.tx.clone();
        let ctx = self.ctx.clone();
        self.rt.spawn(async move {
            if let Err(e) = core.logout(wipe).await {
                let _ = tx.send(UiUpdate::Error(e));
            }
            ctx.request_repaint();
        });
    }

    pub fn drain_updates(&mut self, is_watch: bool) {
        while let Ok(upd) = self.rx.try_recv() {
            match upd {
                UiUpdate::SessionRestored { logged_in, uid } => {
                    if logged_in {
                        self.me_uid = uid;
                        self.screen = Screen::Main;
                        self.load_threads_local_now();
                        if let Some(first) = self.threads.first().map(|t| t.id.clone()) {
                            self.open_thread(&first);
                        }
                        self.spawn_load_me();
                        self.spawn_refresh_threads();
                    } else {
                        self.screen = Screen::Login;
                        self.spawn_qr_start();
                    }
                }
                UiUpdate::MeProfile {
                    uid,
                    name,
                    avatar: _,
                    phone,
                } => {
                    if !uid.is_empty() {
                        self.me_uid = uid;
                    }
                    if !name.is_empty() {
                        self.me_name = name;
                    }
                    if !phone.is_empty() {
                        self.me_phone = phone;
                    }
                }
                UiUpdate::QrStatus(v) => {
                    let state = v.get("state").and_then(|x| x.as_str()).unwrap_or("");
                    if let Some(b64) = v.get("qr_image").and_then(|x| x.as_str()) {
                        if let Ok(bytes) = base64::engine::general_purpose::STANDARD.decode(b64.trim())
                        {
                            self.qr_texture = decode_qr_texture(&self.ctx, &bytes);
                            self.qr.qr_png_bytes = Some(bytes);
                        }
                    }
                    self.qr.loading = false;
                    match state {
                        "starting" => {
                            self.qr.status_text = "Đang khởi tạo QR...".to_string();
                        }
                        "waiting" => {
                            self.qr.status_text = "Quét mã QR bằng Zalo trên điện thoại".to_string();
                            self.qr.error = None;
                        }
                        "scanned" => {
                            let name = v.get("name").and_then(|x| x.as_str()).unwrap_or("");
                            self.qr.scanned_name = name.to_string();
                            self.qr.status_text = if name.is_empty() {
                                "Đã quét! Xác nhận đăng nhập trên điện thoại".to_string()
                            } else {
                                format!("Đã quét ({name})! Bấm xác nhận trên điện thoại")
                            };
                        }
                        "confirmed" => {
                            self.qr.status_text = "Đang hoàn tất đăng nhập...".to_string();
                        }
                        "expired" => {
                            self.qr.status_text = "Mã QR đã hết hạn".to_string();
                            self.qr.error = Some("Mã QR đã hết hạn. Bấm Lấy mã mới.".to_string());
                        }
                        "error" => {
                            let msg = v
                                .get("message")
                                .and_then(|x| x.as_str())
                                .unwrap_or("Lỗi đăng nhập QR")
                                .to_string();
                            self.qr.status_text = msg.clone();
                            self.qr.error = Some(msg);
                        }
                        _ => {}
                    }
                }
                UiUpdate::QrError(e) => {
                    self.qr.loading = false;
                    self.qr.error = Some(e);
                }
                UiUpdate::QrDone { uid } => {
                    self.me_uid = uid;
                    self.qr = QrState::default();
                    self.qr_texture = None;
                    self.screen = Screen::Main;
                    self.load_threads_local_now();
                    self.spawn_load_me();
                    self.spawn_refresh_threads();
                }
                UiUpdate::SessionExpired | UiUpdate::LoggedOut => {
                    self.screen = Screen::Login;
                    self.threads.clear();
                    self.messages.clear();
                    self.friends.clear();
                    self.selected_thread = None;
                    self.call = None;
                    self.textures.clear();
                    self.spawn_qr_start();
                }
                UiUpdate::ThreadsLoaded(items) => {
                    self.threads_loading = false;
                    self.threads = items;
                }
                UiUpdate::HistoryLoaded {
                    thread_id,
                    append_older,
                    items,
                } => {
                    self.messages_loading = false;
                    if self.selected_thread.as_deref() == Some(thread_id.as_str()) {
                        if append_older {
                            let mut merged = items;
                            for existing in &self.messages {
                                if !merged.iter().any(|m| {
                                    (!m.msg_id.is_empty() && m.msg_id == existing.msg_id)
                                        || (!m.cli_id.is_empty() && m.cli_id == existing.cli_id)
                                }) {
                                    merged.push(existing.clone());
                                }
                            }
                            merged.sort_by_key(|m| m.ts);
                            self.messages = merged;
                        } else {
                            self.messages = items;
                        }
                    }
                }
                UiUpdate::FriendsLoaded(items) => {
                    self.friends_loading = false;
                    self.friends = items;
                }
                UiUpdate::SyncProgress {
                    running,
                    status,
                    messages,
                } => {
                    self.sync_running = running;
                    self.sync_status = status;
                    self.sync_messages = messages;
                    if !running && messages > 0 {
                        self.spawn_refresh_threads();
                    }
                }
                UiUpdate::ChatEvent(ev) => {
                    let ev_type = ev.get("type").and_then(|x| x.as_str()).unwrap_or("");
                    let tid = ev.get("thread_id").and_then(|x| x.as_str()).unwrap_or("");
                    if ev_type == "message" && !tid.is_empty() {
                        if self.selected_thread.as_deref() == Some(tid) {
                            let msg = parse_message_value(&ev);
                            if !self.messages.iter().any(|m| {
                                (!msg.msg_id.is_empty() && m.msg_id == msg.msg_id)
                                    || (!msg.cli_id.is_empty() && m.cli_id == msg.cli_id)
                            }) {
                                self.messages.push(msg);
                            }
                            self.core.mark_thread_read(tid);
                        }
                        self.load_threads_local_now();
                    } else if matches!(
                        ev_type,
                        "reaction" | "recall" | "delete" | "retime" | "clear_unread"
                    ) {
                        if self.selected_thread.as_deref() == Some(tid) {
                            if let Ok(vals) = self.core.history_local(tid, None, None, 40) {
                                self.messages = vals.iter().map(parse_message_value).collect();
                            }
                        }
                        self.load_threads_local_now();
                    }
                }
                UiUpdate::CallState(v) => {
                    self.apply_call_state(v, false);
                }
                UiUpdate::GroupCallState(v) => {
                    self.apply_call_state(v, true);
                }
                UiUpdate::PhotoDecoded {
                    url,
                    width,
                    height,
                    rgba,
                } => {
                    let max_tex = if is_watch { 32 } else { 96 };
                    self.textures
                        .insert(&self.ctx, url, width, height, rgba, max_tex);
                }
                UiUpdate::Toast(msg) => {
                    self.toast = Some((msg, std::time::Instant::now()));
                }
                UiUpdate::Error(err) => {
                    self.threads_loading = false;
                    self.messages_loading = false;
                    self.friends_loading = false;
                    self.toast = Some((format!("Lỗi: {err}"), std::time::Instant::now()));
                }
            }
        }
    }

    fn apply_call_state(&mut self, v: Value, is_group: bool) {
        let state = json_str(v.get("state").or_else(|| v.get("status")));
        let low = state.to_ascii_lowercase();
        if matches!(
            low.as_str(),
            "ended" | "idle" | "declined" | "missed" | "cancelled" | "failed"
        ) {
            self.call = None;
            return;
        }
        let call_id = json_str(v.get("callId").or_else(|| v.get("call_id")));
        let peer_id = json_str(
            v.get("peerId")
                .or_else(|| v.get("peer_uid"))
                .or_else(|| v.get("groupId")),
        );
        let peer_name = {
            let raw = json_str(
                v.get("peerName")
                    .or_else(|| v.get("peer_name"))
                    .or_else(|| v.get("groupName"))
                    .or_else(|| v.get("callerName")),
            );
            if raw.is_empty() {
                peer_id.clone()
            } else {
                raw
            }
        };
        let incoming = low == "ringing" || v.get("incoming").and_then(|x| x.as_bool()).unwrap_or(false);
        let video = v.get("video").and_then(|x| x.as_bool()).unwrap_or(false);
        let muted = self.call.as_ref().map(|c| c.muted).unwrap_or(false);
        let speaker_off = self.call.as_ref().map(|c| c.speaker_off).unwrap_or(false);

        self.call = Some(CallOverlay {
            active: true,
            is_group,
            incoming,
            call_id,
            peer_id,
            peer_name,
            status: if state.is_empty() {
                "Đang kết nối...".to_string()
            } else {
                state
            },
            video,
            muted,
            speaker_off,
        });
    }
}

fn decode_qr_texture(ctx: &egui::Context, png_bytes: &[u8]) -> Option<egui::TextureHandle> {
    let img = image::load_from_memory(png_bytes).ok()?;
    let rgba = img.to_rgba8();
    let w = rgba.width() as usize;
    let h = rgba.height() as usize;
    let color = egui::ColorImage::from_rgba_unmultiplied([w, h], rgba.as_raw());
    Some(ctx.load_texture("login_qr", color, egui::TextureOptions::NEAREST))
}

fn json_str(v: Option<&Value>) -> String {
    match v {
        Some(Value::String(s)) => s.clone(),
        Some(Value::Number(n)) => n.to_string(),
        _ => String::new(),
    }
}

fn parse_thread_value(v: &Value) -> ThreadItem {
    ThreadItem {
        id: json_str(v.get("id")),
        name: json_str(v.get("name")),
        last: json_str(v.get("last")),
        avatar: json_str(v.get("avatar")),
        group: v.get("group").and_then(|x| x.as_bool()).unwrap_or(false),
        oa: v.get("oa").and_then(|x| x.as_bool()).unwrap_or(false),
        cloud: v.get("cloud").and_then(|x| x.as_bool()).unwrap_or(false),
        unread: v.get("unread").and_then(|x| x.as_i64()).unwrap_or(0),
        last_ts: v.get("lastTs").and_then(|x| x.as_i64()).unwrap_or(0),
        pinned: v.get("pinned").and_then(|x| x.as_bool()).unwrap_or(false),
        muted: v.get("muted").and_then(|x| x.as_bool()).unwrap_or(false),
        hidden: v.get("hidden").and_then(|x| x.as_bool()).unwrap_or(false),
        last_mine: v.get("lastMine").and_then(|x| x.as_bool()).unwrap_or(false),
        last_sender: json_str(v.get("lastSender")),
    }
}

fn sort_threads(list: &mut [ThreadItem]) {
    list.sort_by(|a, b| {
        b.pinned
            .cmp(&a.pinned)
            .then_with(|| b.last_ts.cmp(&a.last_ts))
            .then_with(|| a.name.cmp(&b.name))
    });
}

fn parse_message_value(v: &Value) -> MessageItem {
    let from = json_str(v.get("from"));
    let from_me = from == "me" || v.get("mine").and_then(|x| x.as_bool()).unwrap_or(false);
    let msg_type = json_str(v.get("msg_type"));
    let raw_content = json_str(v.get("content"));
    let content_json: Value = serde_json::from_str(&raw_content).unwrap_or(Value::Null);

    let mut photo_url = String::new();
    let mut file_name = String::new();
    if matches!(
        msg_type.as_str(),
        "chat.photo" | "chat.doodle" | "chat.gif" | "chat.video.msg" | "chat.video"
    ) {
        photo_url = json_str(
            content_json
                .get("thumb")
                .or_else(|| content_json.get("href"))
                .or_else(|| content_json.get("hdUrl")),
        );
    } else if matches!(msg_type.as_str(), "share.file" | "chat.file") {
        file_name = json_str(content_json.get("title"));
    }

    let quote = content_json.get("quote").and_then(|q| {
        let msg = json_str(q.get("msg"));
        let author = json_str(q.get("fromD"));
        if msg.is_empty() && author.is_empty() {
            None
        } else {
            Some(QuotePreview { author, msg })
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
    let reactions: Vec<ReactionBadge> = react_counts
        .into_iter()
        .map(|(icon, count)| ReactionBadge { icon, count })
        .collect();

    let (poll_id, poll_question, poll_options) = parse_poll_from_content(&msg_type, &content_json);

    let recalled = msg_type == "chat.undo" || msg_type == "recall";
    let mut text = json_str(v.get("text"));
    if recalled && text.trim().is_empty() {
        text = "Tin nhắn đã được thu hồi".to_string();
    }

    MessageItem {
        msg_id: json_str(v.get("msgId").or_else(|| v.get("msg_id"))),
        cli_id: json_str(v.get("cliMsgId").or_else(|| v.get("cli_id"))),
        from_me,
        sender: json_str(v.get("sender")),
        sender_uid: json_str(v.get("senderUid").or_else(|| v.get("sender_uid"))),
        text,
        ts: v.get("ts").and_then(|x| x.as_i64()).unwrap_or(0),
        msg_type,
        recalled,
        photo_url,
        file_name,
        quote,
        reactions,
        poll_id,
        poll_question,
        poll_options,
    }
}

fn parse_poll_from_content(
    msg_type: &str,
    c: &Value,
) -> (Option<i64>, String, Vec<(i64, String, i64, bool)>) {
    if !msg_type.contains("poll") {
        return (None, String::new(), Vec::new());
    }
    let p = c.get("params").and_then(|x| {
        if let Some(s) = x.as_str() {
            serde_json::from_str::<Value>(s).ok()
        } else {
            Some(x.clone())
        }
    });
    let obj = p.as_ref().unwrap_or(c);
    let poll_id = obj
        .get("poll_id")
        .or_else(|| obj.get("pollId"))
        .and_then(|x| x.as_i64());
    let question = json_str(obj.get("question"));
    let mut opts = Vec::new();
    if let Some(arr) = obj.get("options").and_then(|x| x.as_array()) {
        for o in arr {
            let oid = o
                .get("option_id")
                .or_else(|| o.get("id"))
                .and_then(|x| x.as_i64())
                .unwrap_or(0);
            let title = json_str(o.get("content").or_else(|| o.get("title")));
            let votes = o.get("total_vote").and_then(|x| x.as_i64()).unwrap_or(0);
            let voted = o.get("voted").and_then(|x| x.as_bool()).unwrap_or(false);
            if oid != 0 && !title.is_empty() {
                opts.push((oid, title, votes, voted));
            }
        }
    }
    (poll_id, question, opts)
}

pub fn format_short_time(ts_ms: i64) -> String {
    if ts_ms <= 0 {
        return String::new();
    }
    let secs = if ts_ms > 10_000_000_000 {
        ts_ms / 1000
    } else {
        ts_ms
    };
    let day_secs = secs.rem_euclid(86_400);
    let h = day_secs / 3600;
    let m = (day_secs % 3600) / 60;
    format!("{h:02}:{m:02}")
}
