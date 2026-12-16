use super::*;
use crate::ui::theme::custom_font::{self, FontError, FontFile};
use std::sync::Arc;

#[derive(Default)]
pub(super) struct Picker {
    pending: Option<gpui::Task<()>>,
    preview: Option<Arc<FontFile>>,
    saving: bool,
}

impl Picker {
    pub(super) fn dismiss(&mut self) -> bool {
        if self.saving {
            return true;
        }
        self.pending.take();
        self.preview.take().is_some()
    }
}

impl SettingsModalView {
    pub(super) fn browse_font(&mut self, cx: &mut Context<Self>) {
        self.font_dropdown_open = false;
        cx.notify();
        if self.font_picker.saving {
            return;
        }
        let s = self.store.read(cx);
        let lang = s.lang();
        let session = s.session_gen;
        let text = cx.text_system().clone();
        self.font_picker.pending = Some(cx.spawn(async move |this, cx| {
            let result = crate::app::spawn_bg(async move {
                let Some(file) = rfd::AsyncFileDialog::new()
                    .set_title(t(lang, "Chọn phông chữ", "Choose a font"))
                    .add_filter("TrueType", &["ttf"])
                    .pick_file()
                    .await
                else {
                    return Ok(None);
                };
                tokio::task::spawn_blocking(move || {
                    FontFile::read(file.path())?.register(&text).map(Some)
                })
                .await
                .unwrap_or(Err(FontError::Invalid))
            })
            .await
            .unwrap_or(Err(FontError::Io));
            let _ = this.update(cx, |view, cx| {
                let s = view.store.read(cx);
                if !s.settings_open || s.session_gen != session || view.tab != SettingsTab::General
                {
                    return;
                }
                match result {
                    Ok(None) => return,
                    Ok(Some(font)) => view.font_picker.preview = Some(Arc::new(font)),
                    Err(err) => {
                        let message = match err {
                            FontError::Invalid => t(
                                lang,
                                "Chọn phông .ttf hợp lệ có chữ cái và chữ số.",
                                "Choose a valid .ttf font with letters and digits.",
                            ),
                            FontError::TooLarge => t(
                                lang,
                                "Tệp phông chữ vượt quá 8 MB.",
                                "Font file exceeds 8 MB.",
                            ),
                            FontError::SessionFull => t(
                                lang,
                                "Hãy mở lại Zalux để thử thêm phông chữ.",
                                "Restart Zalux to preview more fonts.",
                            ),
                            FontError::Io => t(
                                lang,
                                "Không đọc được tệp phông chữ.",
                                "Could not read the font file.",
                            ),
                        };
                        view.store
                            .update(cx, |s, cx| s.show_toast(message, true, cx));
                    }
                }
                cx.notify();
            });
        }));
    }

    fn apply_font(&mut self, cx: &mut Context<Self>) {
        let Some(font) = self.font_picker.preview.clone() else {
            return;
        };
        if self.font_picker.saving {
            return;
        }
        self.font_picker.saving = true;
        self.font_picker.pending.take();
        cx.notify();
        cx.spawn(async move |this, cx| {
            let copy = font.clone();
            let saved = crate::app::tokio_rt()
                .spawn_blocking(move || copy.save(&custom_font::directory()))
                .await;
            let _ = this.update(cx, |view, cx| {
                view.font_picker.saving = false;
                if matches!(saved, Ok(Ok(()))) {
                    font.activate();
                    apply_shell_patch(&view.store, json!({"font_family": "custom"}), None, cx);
                    view.font_picker.preview = None;
                    cx.refresh_windows();
                } else {
                    view.store.update(cx, |s, cx| {
                        s.show_toast(
                            t(
                                s.lang(),
                                "Không lưu được phông chữ. Hãy kiểm tra quyền ghi.",
                                "Could not save the font. Check write permissions.",
                            ),
                            true,
                            cx,
                        );
                    });
                }
                cx.notify();
            });
        })
        .detach();
    }

    pub(super) fn render_font_preview(
        &self,
        lang: Lang,
        pal: Palette,
        cx: &Context<Self>,
    ) -> Option<AnyElement> {
        let font = self.font_picker.preview.as_ref()?;
        let view = cx.entity();
        let cancel = move |_: &mut Window, cx: &mut App| {
            view.update(cx, |v, cx| {
                v.font_picker.dismiss();
                cx.notify();
            })
        };
        let choose = cx.entity();
        let apply = cx.entity();
        let saving = self.font_picker.saving;
        let mut sample = div()
            .flex()
            .flex_col()
            .gap(px(6.0))
            .p(px(14.0))
            .bg(pal.surface2)
            .rounded(px(10.0))
            .border_1()
            .border_color(pal.border)
            .font_family(font.name.clone())
            .text_color(pal.text)
            .child(
                div()
                    .text_size(px(18.0))
                    .font_weight(FontWeight::SEMIBOLD)
                    .child("Tiếng Việt có dấu"),
            )
            .child(
                div()
                    .text_size(px(14.0))
                    .child("Hẹn gặp bạn lúc 8 giờ tối nhé! 😊"),
            )
            .child(
                div()
                    .text_size(px(13.0))
                    .text_color(pal.muted)
                    .child("Aa Ăă Ââ Đđ Êê Ôô Ơơ Ưư  ·  0123456789"),
            );
        sample.text_style().font_fallbacks = Some(crate::ui::theme::font_fallbacks(true));
        let card = div()
            .w(px(436.0))
            .max_w_full()
            .rounded(px(16.0))
            .overflow_hidden()
            .bg(pal.surface)
            .border_1()
            .border_color(pal.border_strong)
            .shadow_lg()
            .flex()
            .flex_col()
            .child(modal_header(
                t(lang, "Xem trước phông chữ", "Font preview"),
                pal,
                cancel.clone(),
            ))
            .child(
                div()
                    .p(px(16.0))
                    .flex()
                    .flex_col()
                    .gap(px(12.0))
                    .child(
                        div()
                            .flex()
                            .items_center()
                            .gap(px(8.0))
                            .child(
                                div()
                                    .min_w_0()
                                    .truncate()
                                    .text_size(px(14.0))
                                    .text_color(pal.text)
                                    .font_weight(FontWeight::SEMIBOLD)
                                    .child(font.name.clone()),
                            )
                            .child(pill_badge("TTF", pal.accent_soft, pal.accent_fg)),
                    )
                    .child(sample)
                    .when(font.missing_vietnamese, |d| {
                        d.child(div().text_color(pal.muted).text_size(px(12.0)).child(t(
                            lang,
                            "Một số chữ tiếng Việt sẽ dùng phông dự phòng.",
                            "Some Vietnamese letters will use a fallback font.",
                        )))
                    }),
            )
            .child(
                div()
                    .flex()
                    .items_center()
                    .justify_between()
                    .px(px(16.0))
                    .py(px(12.0))
                    .border_t_1()
                    .border_color(pal.line_soft)
                    .child(action_btn(
                        "font-browse",
                        t(lang, "Duyệt…", "Browse…"),
                        false,
                        false,
                        pal,
                        move |_, cx| choose.update(cx, |v, cx| v.browse_font(cx)),
                    ))
                    .child(
                        div()
                            .flex()
                            .gap(px(8.0))
                            .child(action_btn(
                                "font-cancel",
                                t(lang, "Huỷ", "Cancel"),
                                false,
                                false,
                                pal,
                                cancel.clone(),
                            ))
                            .child(action_btn(
                                "font-apply",
                                if saving {
                                    t(lang, "Đang lưu…", "Saving…")
                                } else {
                                    t(lang, "Áp dụng", "Apply")
                                },
                                true,
                                false,
                                pal,
                                move |_, cx| apply.update(cx, |v, cx| v.apply_font(cx)),
                            )),
                    ),
            );
        Some(modal_backdrop("font-preview", pal, cancel, card))
    }
}
