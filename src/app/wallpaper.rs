//! Chỉ giữ nền chung, nền của chat đang mở và bản xem trước chưa lưu.
mod photo;

use gpui::{App, AsyncApp, Entity};
use std::time::Duration;

use super::{spawn_bg, tokio_rt, AppStore};
use crate::api;
use crate::i18n::t;
pub use photo::{Effects, Picture};
pub use zalo_app::db::wallpaper::Preset;

#[derive(Default)]
struct Slot {
    picture: Option<Picture>,
    loading: bool,
    failed: bool,
}

#[derive(Default)]
pub struct Wallpapers {
    uid: String,
    session_gen: u64,
    db_gen: u64,
    active: Option<String>,
    thread_seq: u64,
    common: Slot,
    thread: Slot,
    edit_seq: u64,
    pub editor: Option<Editor>,
}

#[derive(Default)]
pub struct Editor {
    tid: Option<String>,
    pub draft: Option<Picture>,
    pub dirty: bool,
    pub busy: bool,
    saving: bool,
}

impl Editor {
    pub fn per_chat(&self) -> bool {
        self.tid.is_some()
    }
}

impl Wallpapers {
    fn slot(&mut self, per_chat: bool) -> &mut Slot {
        if per_chat {
            &mut self.thread
        } else {
            &mut self.common
        }
    }

    pub fn current(&self, tid: &str) -> Option<&Picture> {
        if self.thread.loading || self.active.as_deref() != Some(tid) {
            return None;
        }
        self.thread
            .picture
            .as_ref()
            .or(self.common.picture.as_ref())
    }

    pub fn preview<'a>(&'a self, editor: &'a Editor) -> Option<&'a Picture> {
        editor.draft.as_ref().or_else(|| {
            if editor.per_chat() {
                self.common.picture.as_ref()
            } else {
                None
            }
        })
    }

    pub fn failed(&self, editor: &Editor) -> bool {
        !editor.dirty
            && if editor.per_chat() {
                self.thread.failed
            } else {
                self.common.failed
            }
    }
}

/// Chỉ truy vấn lại khi đổi tài khoản hoặc hội thoại, không đọc SQLite lúc vẽ tin.
pub fn sync(store: &Entity<AppStore>, cx: &mut App) {
    let s = store.read(cx);
    if !s.logged_in || s.my_uid.is_empty() {
        return;
    }
    let db_gen = api::wallpaper_db_gen();
    let account_changed = s.wallpaper.uid != s.my_uid
        || s.wallpaper.session_gen != s.session_gen
        || s.wallpaper.db_gen != db_gen;
    if !account_changed && s.wallpaper.active == s.active {
        return;
    }
    let active = store.update(cx, |s, _| {
        let w = &mut s.wallpaper;
        if account_changed {
            *w = Wallpapers {
                uid: s.my_uid.clone(),
                session_gen: s.session_gen,
                db_gen,
                ..Default::default()
            };
        }
        w.thread_seq = w.thread_seq.wrapping_add(1);
        w.active.clone_from(&s.active);
        w.thread = Slot::default();
        if w.editor.as_ref().is_some_and(Editor::per_chat) {
            w.editor = None;
        }
        s.active.clone()
    });
    if account_changed {
        load(store.clone(), None, cx);
    }
    if active.is_some() {
        load(store.clone(), active, cx);
    }
}

fn load(store: Entity<AppStore>, tid: Option<String>, cx: &mut App) {
    let per_chat = tid.is_some();
    let (uid, session, db_gen, seq) = store.update(cx, |s, _| {
        let w = &mut s.wallpaper;
        w.slot(per_chat).loading = true;
        (s.my_uid.clone(), s.session_gen, w.db_gen, w.thread_seq)
    });
    let valid = move |s: &AppStore| {
        s.logged_in
            && s.session_gen == session
            && s.wallpaper.db_gen == db_gen
            && api::wallpaper_db_gen() == db_gen
            && s.wallpaper.uid == s.my_uid
            && (!per_chat || (s.wallpaper.thread_seq == seq && s.active == s.wallpaper.active))
    };
    cx.spawn(async move |cx: &mut AsyncApp| {
        // Không giải mã cả loạt ảnh khi chuyển nhanh qua nhiều cuộc trò chuyện.
        if per_chat {
            cx.background_executor()
                .timer(Duration::from_millis(60))
                .await;
            if !store.read_with(cx, |s, _| valid(s)) {
                return;
            }
        }
        let result = tokio_rt()
            .spawn_blocking(move || {
                api::load_wallpaper(&uid, db_gen, tid.as_deref())
                    .map_err(|_| ())?
                    .map(|(source, effects)| Picture::render(source.into(), effects).ok_or(()))
                    .transpose()
            })
            .await
            .unwrap_or(Err(()));
        store.update(cx, |s, cx| {
            if valid(s) {
                *s.wallpaper.slot(per_chat) = Slot {
                    loading: false,
                    failed: result.is_err(),
                    picture: result.ok().flatten(),
                };
                cx.notify();
            }
        });
    })
    .detach();
}

pub fn open(store: &Entity<AppStore>, tid: Option<String>, cx: &mut App) {
    store.update(cx, |s, cx| {
        s.close_popovers();
        let w = &mut s.wallpaper;
        if tid.is_some() && tid != w.active {
            return;
        }
        let slot = w.slot(tid.is_some());
        if slot.loading {
            s.show_toast(
                t(
                    s.lang(),
                    "Đang tải hình nền, thử lại sau giây lát",
                    "Wallpaper is still loading. Please try again.",
                ),
                false,
                cx,
            );
            return;
        }
        let draft = slot.picture.clone();
        w.edit_seq = w.edit_seq.wrapping_add(1);
        w.editor = Some(Editor {
            tid,
            draft,
            ..Default::default()
        });
        cx.notify();
    });
}

pub fn close(store: &Entity<AppStore>, cx: &mut App) {
    store.update(cx, |s, cx| {
        if !s.wallpaper.editor.as_ref().is_some_and(|e| e.saving) {
            s.wallpaper.editor = None;
            cx.notify();
        }
    });
}

#[derive(Clone, Copy)]
pub enum Change {
    Pick,
    Preset(Preset),
    Adjust(Effects),
    Reset,
    Save,
}

pub fn change(store: &Entity<AppStore>, change: Change, cx: &mut App) {
    let store = store.clone();
    let Some((tid, draft, seq, session, uid, db_gen)) = store.update(cx, |s, cx| {
        let w = &mut s.wallpaper;
        let e = w.editor.as_mut()?;
        if e.busy || (matches!(change, Change::Save) && !e.dirty) {
            return None;
        }
        cx.notify();
        match change {
            Change::Reset => {
                e.draft = None;
                e.dirty = true;
                return None;
            }
            Change::Adjust(effects) => {
                let draft = e.draft.as_mut()?;
                if effects.blur == draft.effects.blur {
                    draft.effects = effects;
                    e.dirty = true;
                    return None;
                }
            }
            _ => {}
        }
        e.busy = true;
        e.saving = matches!(change, Change::Save);
        Some((
            e.tid.clone(),
            e.draft.clone(),
            w.edit_seq,
            s.session_gen,
            s.my_uid.clone(),
            w.db_gen,
        ))
    }) else {
        return;
    };
    let title = t(store.read(cx).lang(), "Chọn hình nền", "Choose wallpaper");
    cx.spawn(async move |cx: &mut AsyncApp| {
        let result = spawn_bg(async move {
            let path = if matches!(change, Change::Pick) {
                let file = rfd::AsyncFileDialog::new()
                    .set_title(title)
                    .add_filter("JPEG, PNG, WebP", &["jpeg", "jpg", "png", "webp"])
                    .pick_file()
                    .await;
                let Some(file) = file else { return Ok(None) };
                Some(file.path().to_owned())
            } else {
                None
            };
            tokio::task::spawn_blocking(move || match change {
                Change::Preset(id) => {
                    let effects = draft.map(|p| p.effects).unwrap_or_default();
                    Picture::render(id.svg().into(), effects)
                        .map(Some)
                        .ok_or(())
                }
                Change::Pick => Picture::import(&path.ok_or(())?).map(Some).ok_or(()),
                Change::Adjust(effects) => draft.ok_or(())?.adjust(effects).map(Some).ok_or(()),
                Change::Save => {
                    let value = draft.as_ref().map(Picture::source);
                    api::save_wallpaper(&uid, db_gen, tid.as_deref(), value).map_err(|_| ())?;
                    Ok(draft)
                }
                Change::Reset => unreachable!(),
            })
            .await
            .map_err(|_| ())?
        })
        .await
        .unwrap_or(Err(()));
        store.update(cx, |s, cx| {
            let w = &mut s.wallpaper;
            if !s.logged_in
                || s.session_gen != session
                || w.db_gen != db_gen
                || api::wallpaper_db_gen() != db_gen
                || w.uid != s.my_uid
                || w.edit_seq != seq
            {
                return;
            }
            let Some(e) = &mut w.editor else { return };
            e.busy = false;
            e.saving = false;
            match result {
                Ok(picture) if matches!(change, Change::Save) => {
                    let per_chat = e.per_chat();
                    *w.slot(per_chat) = Slot {
                        picture,
                        ..Default::default()
                    };
                    w.editor = None;
                }
                Ok(Some(picture)) => {
                    e.draft = Some(picture);
                    e.dirty = true;
                }
                Ok(None) => {}
                Err(()) => {
                    let msg = if matches!(change, Change::Save) {
                        t(
                            s.lang(),
                            "Không lưu được hình nền",
                            "Could not save wallpaper",
                        )
                    } else {
                        t(
                            s.lang(),
                            "Không đọc được ảnh. Chọn JPEG, PNG hoặc WebP tối đa 16 MB, 24 MP.",
                            "Cannot load image. Choose a JPEG, PNG or WebP up to 16 MB and 24 MP.",
                        )
                    };
                    s.show_toast(msg, true, cx);
                }
            }
            cx.notify();
        });
    })
    .detach();
}
