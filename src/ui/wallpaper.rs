//! Cùng một lớp nền cho khung tin nhắn và bản xem trước.
use gpui::prelude::*;
use gpui::{
    div, img, linear_color_stop, linear_gradient, px, AnyElement, App, Div, Entity, FontWeight,
    Image, ImageFormat, ObjectFit,
};
use gpui_component::tooltip::Tooltip;
use std::sync::{Arc, LazyLock};

use super::common::{modal_backdrop, modal_header};
use super::icons::{icon, IconKind};
use super::stepped_slider::{Scale, SteppedSlider};
use super::theme::{hexa, Palette};
use crate::app::wallpaper::{self, Change, Effects, Picture, Preset};
use crate::app::AppStore;
use crate::i18n::{t, Lang};
use std::rc::Rc;

pub fn background(picture: &Picture) -> Div {
    layer(picture, 0.)
}

fn layer(picture: &Picture, radius: f32) -> Div {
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
                .absolute()
                .top_0()
                .left_0()
                .size_full()
                .max_h_full()
                .max_w_full()
                .rounded(px(radius))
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
                    .rounded(px(radius))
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
        .border_1()
        .border_color(pal.border_strong)
        .bg(pal.chat_bg)
        .children(picture.map(|picture| layer(picture, 11.)))
        .child(
            div()
                .size_full()
                .flex()
                .flex_col()
                .justify_center()
                .gap(px(9.0))
                .px(px(14.0))
                .child(
                    div().flex().justify_center().child(
                        div()
                            .px(px(12.))
                            .py(px(3.5))
                            .rounded_full()
                            .bg(pal.surface)
                            .border_1()
                            .border_color(pal.border)
                            .text_size(px(11.5))
                            .font_weight(FontWeight::MEDIUM)
                            .text_color(pal.text2)
                            .child(t(lang, "Hôm nay", "Today")),
                    ),
                )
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
               scale,
               steps: &'static [i16],
               value,
               default,
               format: fn(i16, Lang) -> String,
               release_only,
               apply: fn(&mut Effects, i16)| {
        let st = store.clone();
        SteppedSlider {
            id: id.into(),
            scale,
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
        .flex_shrink_0()
        .bg(pal.surface2)
        .rounded(px(12.))
        .border_1()
        .border_color(pal.border)
        .child(row(
            "wall-opacity",
            t(lang, "Độ đậm", "Opacity"),
            Scale::Progressive,
            &[20, 40, 60, 80, 100],
            effects.opacity.into(),
            defaults.opacity.into(),
            |v, _| format!("{v}%"),
            false,
            |fx, v| fx.opacity = v as u8,
        ))
        .child(div().h(px(1.)).mx(px(12.)).bg(pal.line_soft))
        .child(row(
            "wall-light",
            t(lang, "Độ sáng", "Brightness"),
            Scale::Bipolar,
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
        .child(div().h(px(1.)).mx(px(12.)).bg(pal.line_soft))
        .child(row(
            "wall-blur",
            t(lang, "Làm mờ", "Blur"),
            Scale::Progressive,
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

fn presets(store: &Entity<AppStore>, editor: &wallpaper::Editor, pal: Palette, lang: Lang) -> Div {
    // GPUI nạp và cache ảnh thu nhỏ 48×36, chỉ dựng bản lớn khi chọn.
    static THUMBS: LazyLock<[Arc<Image>; Preset::ALL.len()]> = LazyLock::new(|| {
        Preset::ALL.map(|id| Arc::new(Image::from_bytes(ImageFormat::Svg, id.svg().to_vec())))
    });
    let current = editor
        .draft
        .as_ref()
        .and_then(|p| Preset::from_svg(p.source().0));
    let mut strip = div().flex().items_center().gap(px(5.)).flex_shrink_0();
    for (i, id) in Preset::ALL.into_iter().enumerate() {
        let title = match id {
            Preset::TeaHills => t(lang, "Đồi trà", "Tea hills"),
            Preset::Harbour => t(lang, "Cửa biển", "Harbour"),
            Preset::Bamboo => t(lang, "Mành tre", "Bamboo"),
            Preset::Tide => t(lang, "Thuỷ triều", "Tide"),
            Preset::Courtyard => t(lang, "Hiên nắng", "Sunlit courtyard"),
        };
        let st = store.clone();
        let selected = current == Some(id);
        strip = strip.child(
            div()
                .id(("wall-preset", i))
                .size(px(28.))
                .rounded(px(8.))
                .overflow_hidden()
                .aria_label(title)
                .tooltip(move |window, cx| Tooltip::new(title).build(window, cx))
                .border_1()
                .border_color(pal.border_strong)
                .when(selected, |d| {
                    d.border_2().border_color(pal.accent).p(px(1.))
                })
                .when(!editor.busy && !selected, |d| {
                    d.cursor_pointer()
                        .hover(move |h| h.border_color(pal.accent))
                        .on_click(move |_, _, cx| wallpaper::change(&st, Change::Preset(id), cx))
                })
                .child(
                    img(THUMBS[i].clone())
                        .size_full()
                        .rounded(px(6.))
                        .object_fit(ObjectFit::Cover),
                ),
        );
    }
    strip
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
            t(lang, "Mặc định", "Reset"),
            t(
                lang,
                "Áp dụng trên máy này cho các cuộc trò chuyện chưa có nền riêng.",
                "For chats without a custom wallpaper on this device.",
            ),
        )
    };
    let button = |id: &'static str, label: &'static str| {
        div()
            .id(id)
            .flex()
            .items_center()
            .justify_center()
            .gap(px(6.))
            .rounded(px(8.))
            .h(px(32.))
            .px(px(10.))
            .font_weight(FontWeight::MEDIUM)
            .text_size(px(13.))
            .text_color(pal.text2)
            .child(label)
    };
    let pick = store.clone();
    let restore = store.clone();
    let mut actions = div()
        .flex()
        .flex_wrap()
        .flex_shrink_0()
        .items_center()
        .justify_between()
        .gap(px(6.))
        .child(
            div()
                .flex()
                .items_center()
                .gap(px(10.))
                .child(
                    button("wall-pick", t(lang, "Chọn ảnh", "Choose image"))
                        .flex_row_reverse()
                        .hover(move |h| h.bg(pal.surface3))
                        .bg(pal.surface2)
                        .border_1()
                        .border_color(pal.border)
                        .child(icon(IconKind::Image, 15., pal.text2))
                        .when(!editor.busy, |d| {
                            d.cursor_pointer().on_click(move |_, _, cx| {
                                wallpaper::change(&pick, Change::Pick, cx)
                            })
                        }),
                )
                .child(presets(store, editor, pal, lang)),
        );
    if editor.draft.is_some() || w.failed(editor) {
        actions = actions.child(
            button("wall-reset", reset)
                .flex_row_reverse()
                .hover(move |h| h.bg(pal.hover_subtle))
                .child(icon(IconKind::Refresh, 14., pal.muted))
                .when(!editor.busy, |d| {
                    d.cursor_pointer()
                        .on_click(move |_, _, cx| wallpaper::change(&restore, Change::Reset, cx))
                }),
        );
    }
    let mut body = div()
        .id("wall-scroll")
        .overflow_y_scroll()
        .min_h_0()
        .flex()
        .flex_col()
        .px(px(16.0))
        .py(px(14.))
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
    let cancel = store.clone();
    let save = store.clone();
    let enabled = editor.dirty && !editor.busy;
    let footer = div()
        .flex()
        .flex_shrink_0()
        .justify_end()
        .items_center()
        .gap(px(8.0))
        .border_t_1()
        .border_color(pal.border)
        .px(px(16.))
        .py(px(12.))
        .when(editor.busy, |d| {
            d.child(
                div()
                    .flex_1()
                    .text_size(px(12.))
                    .text_color(pal.muted)
                    .child(t(lang, "Đang xử lý…", "Working…")),
            )
        })
        .child(
            button("wall-cancel", t(lang, "Hủy", "Cancel"))
                .hover(move |h| h.bg(pal.hover_subtle))
                .cursor_pointer()
                .on_click(move |_, _, cx| wallpaper::close(&cancel, cx)),
        )
        .child(
            button("wall-apply", t(lang, "Áp dụng", "Apply"))
                .px(px(16.))
                .font_weight(FontWeight::SEMIBOLD)
                .bg(linear_gradient(
                    160.,
                    linear_color_stop(pal.accent_grad_start, 0.),
                    linear_color_stop(pal.accent_grad_end, 1.),
                ))
                .text_color(pal.accent_ink)
                .opacity(if enabled { 1. } else { 0.5 })
                .hover(move |h| {
                    h.bg(linear_gradient(
                        160.,
                        linear_color_stop(pal.accent_grad_hover_start, 0.),
                        linear_color_stop(pal.accent_grad_hover_end, 1.),
                    ))
                })
                .when(enabled, |d| {
                    d.cursor_pointer()
                        .on_click(move |_, _, cx| wallpaper::change(&save, Change::Save, cx))
                }),
        );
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
        .child(
            modal_header(title, pal, close(store.clone()))
                .py(px(13.))
                .flex_shrink_0(),
        )
        .child(body)
        .child(footer);
    Some(modal_backdrop(
        "wallpaper-dialog",
        pal,
        close(store.clone()),
        card,
    ))
}
