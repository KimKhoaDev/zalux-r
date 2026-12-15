//! Cùng một lớp nền cho khung tin nhắn và bản xem trước.
use gpui::prelude::*;
use gpui::{div, img, px, AnyElement, App, Div, Entity, ObjectFit};

use super::common::{action_btn, modal_backdrop, modal_header};
use super::stepped_slider::SteppedSlider;
use super::theme::{hexa, Palette};
use crate::app::wallpaper::{self, Change, Effects, Picture};
use crate::app::AppStore;
use crate::i18n::{t, Lang};
use std::rc::Rc;

pub fn background(picture: &Picture) -> Div {
    let effects = picture.effects;
    let opacity = f32::from(effects.opacity) / 100.0;
    let tint = f32::from(effects.brightness.unsigned_abs()) / 100.0;
    let color = if effects.brightness > 0 { 0xffffff } else { 0 };
    // Trộn lớp sáng/tối vào ảnh, giữ nguyên phần nền giao diện bên dưới.
    div()
        .absolute()
        .top_0()
        .left_0()
        .size_full()
        .overflow_hidden()
        .child(
            img(picture.image())
                .size_full()
                .object_fit(ObjectFit::Cover)
                .opacity(opacity * (1.0 - tint) / (1.0 - opacity * tint)),
        )
        .when(tint > 0.0, |d| {
            d.child(
                div()
                    .absolute()
                    .top_0()
                    .left_0()
                    .size_full()
                    .bg(hexa(color, opacity * tint)),
            )
        })
}

fn preview(picture: Option<&Picture>, pal: Palette, lang: Lang) -> Div {
    let bubble = |mine: bool, text: &'static str| {
        div().flex().w_full().when(mine, |d| d.justify_end()).child(
            div()
                .bg(if mine { pal.mine } else { pal.surface })
                .border_1()
                .border_color(if mine { pal.mine_border } else { pal.border })
                .text_color(pal.text)
                .rounded(px(12.0))
                .px(px(12.0))
                .py(px(8.0))
                .child(text),
        )
    };
    div()
        .relative()
        .w_full()
        .h(px(158.0))
        .flex_shrink_0()
        .rounded(px(12.0))
        .overflow_hidden()
        .bg(pal.chat_bg)
        .children(picture.map(background))
        .child(
            div()
                .size_full()
                .flex()
                .flex_col()
                .justify_center()
                .gap(px(12.0))
                .p(px(16.0))
                .child(bubble(
                    false,
                    t(lang, "Chiều nay cà phê nhé?", "Coffee this afternoon?"),
                ))
                .child(bubble(
                    true,
                    t(lang, "Ok, hẹn bạn lúc 3 giờ!", "Sure, see you at 3!"),
                )),
        )
}

pub fn visible(s: &AppStore) -> bool {
    s.active
        .as_deref()
        .and_then(|id| s.wallpaper.current(id))
        .is_some()
}

fn controls(
    store: &Entity<AppStore>,
    draft: &Picture,
    busy: bool,
    pal: Palette,
    lang: Lang,
) -> Div {
    let effects = draft.effects;
    let defaults = Effects::default();
    let row = |id: &'static str,
               label,
               steps: &'static [i16],
               value,
               default,
               format: fn(i16, Lang) -> String,
               release_only,
               apply: fn(&mut Effects, i16)| {
        let st = store.clone();
        SteppedSlider {
            id: (id, draft.image().id.0).into(),
            label,
            steps,
            value,
            default,
            format,
            disabled: busy,
            release_only,
            pal,
            lang,
            on_change: Rc::new(move |value, cx| {
                let Some(draft) = st
                    .read(cx)
                    .wallpaper
                    .editor
                    .as_ref()
                    .and_then(|e| e.draft.as_ref())
                else {
                    return;
                };
                let mut next = draft.effects;
                apply(&mut next, value);
                if next != draft.effects {
                    wallpaper::change(&st, Change::Adjust(next), cx);
                }
            }),
        }
    };
    div()
        .flex()
        .flex_col()
        .gap(px(8.0))
        .child(row(
            "wall-opacity",
            t(lang, "Độ đậm", "Opacity"),
            &[20, 40, 60, 80, 100],
            effects.opacity.into(),
            defaults.opacity.into(),
            |v, _| format!("{v}%"),
            false,
            |fx, v| fx.opacity = v as u8,
        ))
        .child(row(
            "wall-light",
            t(lang, "Độ sáng", "Brightness"),
            &[-50, -25, 0, 25, 50],
            effects.brightness.into(),
            defaults.brightness.into(),
            |v, _| {
                if v == 0 {
                    "0%".into()
                } else {
                    format!("{v:+}%")
                }
            },
            false,
            |fx, v| fx.brightness = v as i8,
        ))
        .child(row(
            "wall-blur",
            t(lang, "Làm mờ", "Blur"),
            &[0, 4, 8, 16],
            effects.blur.into(),
            defaults.blur.into(),
            |v, lang| {
                match v {
                    0 => t(lang, "Tắt", "Off"),
                    4 => t(lang, "Nhẹ", "Low"),
                    8 => t(lang, "Vừa", "Medium"),
                    _ => t(lang, "Mạnh", "High"),
                }
                .into()
            },
            true,
            |fx, v| fx.blur = v as u8,
        ))
}

pub fn render(store: &Entity<AppStore>, pal: Palette, lang: Lang, cx: &App) -> Option<AnyElement> {
    let w = &store.read(cx).wallpaper;
    let editor = w.editor.as_ref()?;
    let (title, reset, hint) = if editor.per_chat() {
        (
            t(lang, "Hình nền trò chuyện", "Chat wallpaper"),
            t(lang, "Dùng nền chung", "Use default"),
            t(
                lang,
                "Chỉ áp dụng cho cuộc trò chuyện này trên máy bạn.",
                "Only for this chat on this device.",
            ),
        )
    } else {
        (
            t(lang, "Hình nền chung", "Default chat wallpaper"),
            t(lang, "Khôi phục mặc định", "Reset to original"),
            t(
                lang,
                "Áp dụng trên máy này cho các cuộc trò chuyện chưa có nền riêng.",
                "For chats without a custom wallpaper on this device.",
            ),
        )
    };
    let button = |id: &'static str, label: &'static str, primary, change| {
        let st = store.clone();
        action_btn(id, label, primary, false, pal, move |_, cx| {
            wallpaper::change(&st, change, cx)
        })
    };
    let mut actions = div().flex().flex_wrap().items_center().gap(px(8.0));
    if editor.busy {
        actions = actions.child(t(lang, "Đang xử lý…", "Working…"));
    } else {
        actions = actions.child(button(
            "wall-pick",
            t(lang, "Chọn ảnh", "Choose image"),
            false,
            Change::Pick,
        ));
        if editor.draft.is_some() || w.failed(editor) {
            actions = actions.child(button("wall-reset", reset, false, Change::Reset));
        }
    }
    let mut body = div()
        .id("wall-scroll")
        .overflow_y_scroll()
        .min_h_0()
        .flex()
        .flex_col()
        .p(px(16.0))
        .gap(px(12.0))
        .text_size(px(13.0))
        .child(div().text_color(pal.text2).child(hint))
        .child(preview(w.preview(editor), pal, lang))
        .child(actions);
    if w.failed(editor) {
        body = body.child(div().text_color(pal.danger).child(t(
            lang,
            "Không đọc được nền đã lưu. Bạn có thể đặt lại hoặc chọn ảnh mới.",
            "Saved wallpaper unavailable. Reset it or choose another image.",
        )));
    }
    if let Some(draft) = &editor.draft {
        body = body.child(controls(store, draft, editor.busy, pal, lang));
    }
    let close =
        |st: Entity<AppStore>| move |_: &mut gpui::Window, cx: &mut App| wallpaper::close(&st, cx);
    let mut footer = div()
        .flex()
        .flex_shrink_0()
        .justify_end()
        .gap(px(8.0))
        .border_t_1()
        .border_color(pal.border)
        .p(px(12.0))
        .child(action_btn(
            "wall-cancel",
            t(lang, "Hủy", "Cancel"),
            false,
            false,
            pal,
            close(store.clone()),
        ));
    if editor.dirty && !editor.busy {
        footer = footer.child(button(
            "wall-apply",
            t(lang, "Áp dụng", "Apply"),
            true,
            Change::Save,
        ));
    }
    let card = div()
        .flex()
        .flex_col()
        .w(px(480.0))
        .max_w_full()
        .max_h_full()
        .bg(pal.surface)
        .text_color(pal.text)
        .rounded(px(16.0))
        .overflow_hidden()
        .shadow_lg()
        .child(modal_header(title, pal, close(store.clone())).flex_shrink_0())
        .child(body)
        .child(footer);
    Some(modal_backdrop(
        "wallpaper-dialog",
        pal,
        close(store.clone()),
        card,
    ))
}
