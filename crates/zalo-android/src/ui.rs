//! Adaptive Android UI for both smartphones (portrait & landscape/tablet) and smartwatches.

use egui::{
    Align, Button, CentralPanel, Color32, CornerRadius, Frame, Layout, Margin, Panel, RichText,
    ScrollArea, Stroke, TextEdit, Ui, Vec2,
};

use crate::state::{format_short_time, AndroidAppState, MainTab, MessageItem, Screen};
use crate::theme::{card_frame, DisplayProfile, Palette, RoundInsetPref, WatchModePref};

pub fn render_app(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    // Auto-expire toast after 4s without forcing continuous repaints when idle.
    if let Some((_, at)) = &state.toast {
        if at.elapsed() > std::time::Duration::from_secs(4) {
            state.toast = None;
        }
    }

    if let Some((msg, _)) = state.toast.clone() {
        Panel::top("toast_banner")
            .frame(
                Frame::default()
                    .fill(pal.surface_alt)
                    .stroke(Stroke::new(1.0, pal.accent))
                    .inner_margin(Margin::symmetric(10, 6)),
            )
            .show_inside(ui, |ui| {
                ui.horizontal(|ui| {
                    ui.label(
                        RichText::new(msg)
                            .size(dp.font_small)
                            .color(pal.text),
                    );
                    ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                        if ui.small_button("✕").clicked() {
                            state.toast = None;
                        }
                    });
                });
            });
    }

    match state.screen {
        Screen::Booting => render_booting(ui, dp, pal),
        Screen::Login => render_login(state, ui, dp, pal),
        Screen::Main => render_main(state, ui, dp, pal),
    }
}

fn render_booting(ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg))
        .show_inside(ui, |ui| {
            ui.centered_and_justified(|ui| {
                ui.vertical_centered(|ui| {
                    ui.spinner();
                    ui.add_space(8.0);
                    ui.label(
                        RichText::new("Đang khởi động Zalux...")
                            .size(dp.font_body)
                            .color(pal.text),
                    );
                });
            });
        });
}

fn render_login(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg).inner_margin(Margin {
            left: dp.pad_x as i8,
            right: dp.pad_x as i8,
            top: dp.pad_top as i8,
            bottom: dp.pad_bottom as i8,
        }))
        .show_inside(ui, |ui| {
            ScrollArea::vertical()
                .auto_shrink([false, false])
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.label(
                            RichText::new("Zalux")
                                .size(dp.font_title + 4.0)
                                .strong()
                                .color(pal.accent),
                        );
                        ui.add_space(4.0);
                        ui.label(
                            RichText::new(&state.qr.status_text)
                                .size(dp.font_small)
                                .color(pal.text_muted),
                        );
                        ui.add_space(8.0);

                        if let Some(tex) = &state.qr_texture {
                            let max_side = if dp.is_watch {
                                (dp.width - dp.pad_x * 2.0 - 16.0).clamp(110.0, 175.0)
                            } else {
                                (dp.width - dp.pad_x * 2.0 - 32.0).clamp(180.0, 260.0)
                            };
                            Frame::default()
                                .fill(Color32::WHITE)
                                .corner_radius(CornerRadius::same(12))
                                .inner_margin(Margin::same(8))
                                .show(ui, |ui| {
                                    ui.add(
                                        egui::Image::from_texture((
                                            tex.id(),
                                            Vec2::splat(max_side),
                                        ))
                                        .corner_radius(CornerRadius::same(6)),
                                    );
                                });
                        } else if state.qr.loading {
                            ui.add_space(24.0);
                            ui.spinner();
                            ui.add_space(24.0);
                        }

                        if let Some(err) = &state.qr.error {
                            ui.add_space(6.0);
                            ui.label(
                                RichText::new(err)
                                    .size(dp.font_small)
                                    .color(pal.danger),
                            );
                        }

                        ui.add_space(10.0);
                        if ui
                            .add(
                                Button::new(
                                    RichText::new("Lấy mã QR mới")
                                        .size(dp.font_body)
                                        .color(Color32::WHITE),
                                )
                                .fill(pal.accent)
                                .min_size(Vec2::new(140.0, dp.touch_h)),
                            )
                            .clicked()
                        {
                            state.spawn_qr_start();
                        }
                    });
                });
        });
}

fn render_main(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    if let Some(call) = state.call.clone() {
        render_call_overlay(state, ui, dp, pal, &call);
        return;
    }

    if dp.is_two_pane {
        render_two_pane(state, ui, dp, pal);
    } else {
        render_single_pane(state, ui, dp, pal);
    }
}

fn render_call_overlay(
    state: &mut AndroidAppState,
    ui: &mut Ui,
    dp: &DisplayProfile,
    pal: &Palette,
    call: &crate::state::CallOverlay,
) {
    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg).inner_margin(Margin {
            left: dp.pad_x as i8,
            right: dp.pad_x as i8,
            top: dp.pad_top as i8,
            bottom: dp.pad_bottom as i8,
        }))
        .show_inside(ui, |ui| {
            ui.vertical_centered(|ui| {
                ui.add_space(if dp.is_watch { 8.0 } else { 36.0 });
                let badge = if call.is_group {
                    "Cuộc gọi nhóm"
                } else if call.video {
                    "Cuộc gọi video"
                } else {
                    "Cuộc gọi thoại"
                };
                ui.label(
                    RichText::new(badge)
                        .size(dp.font_small)
                        .color(pal.accent),
                );
                ui.add_space(6.0);
                ui.label(
                    RichText::new(&call.peer_name)
                        .size(dp.font_title + 2.0)
                        .strong()
                        .color(pal.text),
                );
                ui.add_space(4.0);
                ui.label(
                    RichText::new(&call.status)
                        .size(dp.font_body)
                        .color(pal.text_muted),
                );
                ui.add_space(if dp.is_watch { 14.0 } else { 32.0 });

                if call.incoming {
                    ui.horizontal(|ui| {
                        if ui
                            .add(
                                Button::new(
                                    RichText::new("Nghe")
                                        .size(dp.font_body)
                                        .color(Color32::WHITE),
                                )
                                .fill(pal.success)
                                .min_size(Vec2::new(88.0, dp.touch_h)),
                            )
                            .clicked()
                        {
                            state.spawn_call_accept(call);
                        }
                        ui.add_space(10.0);
                        if ui
                            .add(
                                Button::new(
                                    RichText::new("Từ chối")
                                        .size(dp.font_body)
                                        .color(Color32::WHITE),
                                )
                                .fill(pal.danger)
                                .min_size(Vec2::new(88.0, dp.touch_h)),
                            )
                            .clicked()
                        {
                            state.spawn_call_decline(call);
                            state.call = None;
                        }
                    });
                } else {
                    ui.horizontal_wrapped(|ui| {
                        let mute_label = if call.muted { "Bật mic" } else { "Tắt mic" };
                        if ui
                            .add(
                                Button::new(
                                    RichText::new(mute_label)
                                        .size(dp.font_small)
                                        .color(pal.text),
                                )
                                .fill(if call.muted {
                                    pal.accent
                                } else {
                                    pal.surface_alt
                                })
                                .min_size(Vec2::new(76.0, dp.touch_h)),
                            )
                            .clicked()
                        {
                            state.spawn_call_mute(!call.muted);
                        }
                        let spk_label = if call.speaker_off {
                            "Bật loa"
                        } else {
                            "Tắt loa"
                        };
                        if ui
                            .add(
                                Button::new(
                                    RichText::new(spk_label)
                                        .size(dp.font_small)
                                        .color(pal.text),
                                )
                                .fill(if call.speaker_off {
                                    pal.accent
                                } else {
                                    pal.surface_alt
                                })
                                .min_size(Vec2::new(76.0, dp.touch_h)),
                            )
                            .clicked()
                        {
                            state.spawn_call_speaker(!call.speaker_off);
                        }
                    });
                    ui.add_space(10.0);
                    if ui
                        .add(
                            Button::new(
                                RichText::new("Kết thúc")
                                    .size(dp.font_body)
                                    .color(Color32::WHITE),
                            )
                            .fill(pal.danger)
                            .min_size(Vec2::new(120.0, dp.touch_h)),
                        )
                        .clicked()
                    {
                        state.spawn_call_hangup(call);
                        state.call = None;
                    }
                }
            });
        });
}

fn render_two_pane(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    let sidebar_w = (dp.width * 0.34).clamp(240.0, 340.0);
    Panel::left("sidebar_pane")
        .default_size(sidebar_w)
        .resizable(false)
        .frame(
            Frame::default()
                .fill(pal.surface)
                .stroke(Stroke::new(1.0, pal.border))
                .inner_margin(Margin::same(8)),
        )
        .show_inside(ui, |ui| {
            render_tab_bar(state, ui, dp, pal);
            ui.add_space(6.0);
            match state.active_tab {
                MainTab::Chats => render_thread_list(state, ui, dp, pal),
                MainTab::Contacts => render_contacts(state, ui, dp, pal),
                MainTab::Settings => render_settings(state, ui, dp, pal),
            }
        });

    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg))
        .show_inside(ui, |ui| {
            if state.selected_thread.is_some() {
                render_chat_view(state, ui, dp, pal, false);
            } else {
                ui.centered_and_justified(|ui| {
                    ui.label(
                        RichText::new("Chọn một hội thoại để bắt đầu")
                            .size(dp.font_body)
                            .color(pal.text_muted),
                    );
                });
            }
        });
}

fn render_single_pane(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    if state.active_tab == MainTab::Chats && state.selected_thread.is_some() {
        render_chat_view(state, ui, dp, pal, true);
        return;
    }

    if !dp.is_watch {
        Panel::bottom("mobile_bottom_nav")
            .frame(
                Frame::default()
                    .fill(pal.surface)
                    .stroke(Stroke::new(1.0, pal.border))
                    .inner_margin(Margin {
                        left: dp.pad_x as i8,
                        right: dp.pad_x as i8,
                        top: 6,
                        bottom: dp.pad_bottom as i8,
                    }),
            )
            .show_inside(ui, |ui| {
                render_tab_bar(state, ui, dp, pal);
            });
    }

    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg).inner_margin(Margin {
            left: dp.pad_x as i8,
            right: dp.pad_x as i8,
            top: dp.pad_top as i8,
            bottom: if dp.is_watch {
                dp.pad_bottom as i8
            } else {
                4
            },
        }))
        .show_inside(ui, |ui| {
            if dp.is_watch {
                render_tab_bar(state, ui, dp, pal);
                ui.add_space(4.0);
            }
            match state.active_tab {
                MainTab::Chats => render_thread_list(state, ui, dp, pal),
                MainTab::Contacts => render_contacts(state, ui, dp, pal),
                MainTab::Settings => render_settings(state, ui, dp, pal),
            }
        });
}

fn render_tab_bar(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    let tabs = [
        (MainTab::Chats, if dp.is_watch { "Chat" } else { "Tin nhắn" }),
        (
            MainTab::Contacts,
            if dp.is_watch { "Bạn" } else { "Danh bạ" },
        ),
        (
            MainTab::Settings,
            if dp.is_watch { "Cài đặt" } else { "Cài đặt" },
        ),
    ];
    ui.columns(tabs.len(), |cols| {
        for (idx, (tab, label)) in tabs.iter().enumerate() {
            let active = state.active_tab == *tab;
            let fill = if active { pal.accent } else { pal.surface_alt };
            let text_col = if active { Color32::WHITE } else { pal.text };
            if cols[idx]
                .add_sized(
                    Vec2::new(cols[idx].available_width(), dp.touch_h.min(36.0)),
                    Button::new(RichText::new(*label).size(dp.font_small).color(text_col))
                        .fill(fill),
                )
                .clicked()
            {
                state.active_tab = *tab;
                if *tab == MainTab::Contacts && state.friends.is_empty() && !state.friends_loading
                {
                    state.spawn_load_friends(false);
                }
            }
        }
    });
}

fn render_thread_list(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    ui.horizontal(|ui| {
        let search_w = (ui.available_width() - 42.0).max(60.0);
        ui.add_sized(
            Vec2::new(search_w, 32.0),
            TextEdit::singleline(&mut state.thread_filter).hint_text("Tìm hội thoại..."),
        );
        if ui
            .add(Button::new("↻").min_size(Vec2::new(34.0, 32.0)))
            .clicked()
        {
            state.spawn_refresh_threads();
        }
    });
    if state.threads_loading {
        ui.horizontal(|ui| {
            ui.spinner();
            ui.label(
                RichText::new("Đang đồng bộ...")
                    .size(dp.font_small)
                    .color(pal.text_muted),
            );
        });
    }
    ui.add_space(4.0);

    let filter = state.thread_filter.trim().to_ascii_lowercase();
    let show_hidden = state.show_hidden;
    let selected = state.selected_thread.clone();
    let mut clicked_id: Option<String> = None;

    ScrollArea::vertical()
        .id_salt("threads_scroll")
        .auto_shrink([false, false])
        .show(ui, |ui| {
            for t in &state.threads {
                if t.hidden && !show_hidden {
                    continue;
                }
                if !filter.is_empty()
                    && !t.name.to_ascii_lowercase().contains(&filter)
                    && !t.last.to_ascii_lowercase().contains(&filter)
                {
                    continue;
                }
                let is_sel = selected.as_deref() == Some(t.id.as_str());
                let row_fill = if is_sel {
                    pal.accent_soft
                } else {
                    pal.surface
                };
                let resp = Frame::default()
                    .fill(row_fill)
                    .stroke(Stroke::new(
                        1.0,
                        if is_sel { pal.accent } else { pal.border },
                    ))
                    .corner_radius(CornerRadius::same(10))
                    .inner_margin(Margin::symmetric(8, 6))
                    .show(ui, |ui| {
                        ui.set_min_width(ui.available_width());
                        ui.horizontal(|ui| {
                            let prefix = if t.pinned {
                                "📌 "
                            } else if t.group {
                                "👥 "
                            } else if t.cloud {
                                "☁ "
                            } else {
                                ""
                            };
                            ui.label(
                                RichText::new(format!("{prefix}{}", t.name))
                                    .size(dp.font_body)
                                    .strong()
                                    .color(pal.text),
                            );
                            ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                                if t.unread > 0 {
                                    Frame::default()
                                        .fill(pal.unread)
                                        .corner_radius(CornerRadius::same(8))
                                        .inner_margin(Margin::symmetric(5, 1))
                                        .show(ui, |ui| {
                                            ui.label(
                                                RichText::new(t.unread.to_string())
                                                    .size(dp.font_small - 1.0)
                                                    .color(Color32::WHITE),
                                            );
                                        });
                                }
                                let ts = format_short_time(t.last_ts);
                                if !ts.is_empty() {
                                    ui.label(
                                        RichText::new(ts)
                                            .size(dp.font_small - 1.0)
                                            .color(pal.text_muted),
                                    );
                                }
                            });
                        });
                        if !t.last.is_empty() {
                            let preview: String = t.last.chars().take(if dp.is_watch { 32 } else { 56 }).collect();
                            ui.label(
                                RichText::new(preview)
                                    .size(dp.font_small)
                                    .color(pal.text_muted),
                            );
                        }
                    })
                    .response
                    .interact(egui::Sense::click());
                if resp.clicked() {
                    clicked_id = Some(t.id.clone());
                }
                ui.add_space(4.0);
            }
        });

    if let Some(tid) = clicked_id {
        state.open_thread(&tid);
    }
}

fn render_chat_view(
    state: &mut AndroidAppState,
    ui: &mut Ui,
    dp: &DisplayProfile,
    pal: &Palette,
    show_back: bool,
) {
    let tid = match state.selected_thread.clone() {
        Some(id) => id,
        None => return,
    };
    let thread_meta = state.threads.iter().find(|t| t.id == tid).cloned();
    let title = thread_meta
        .as_ref()
        .map(|t| t.name.clone())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| tid.clone());
    let is_group = thread_meta.as_ref().map(|t| t.group).unwrap_or(false);
    let is_cloud = thread_meta.as_ref().map(|t| t.cloud).unwrap_or(false);

    // Top chat header
    Panel::top("chat_header")
        .frame(
            Frame::default()
                .fill(pal.surface)
                .stroke(Stroke::new(1.0, pal.border))
                .inner_margin(Margin {
                    left: dp.pad_x as i8,
                    right: dp.pad_x as i8,
                    top: if show_back { dp.pad_top as i8 } else { 6 },
                    bottom: 6,
                }),
        )
        .show_inside(ui, |ui| {
            ui.horizontal(|ui| {
                if show_back {
                    if ui
                        .add(
                            Button::new(RichText::new("←").size(dp.font_body).color(pal.text))
                                .min_size(Vec2::new(34.0, 32.0)),
                        )
                        .clicked()
                    {
                        state.selected_thread = None;
                        state.action_msg = None;
                        state.reply_to = None;
                        return;
                    }
                }
                let shown_title: String = title.chars().take(if dp.is_watch { 16 } else { 28 }).collect();
                ui.label(
                    RichText::new(shown_title)
                        .size(dp.font_body)
                        .strong()
                        .color(pal.text),
                );
                ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                    if !is_cloud
                        && ui
                            .add(Button::new("📞").min_size(Vec2::new(32.0, 30.0)))
                            .clicked()
                    {
                        state.spawn_call_invite(&tid, &title, is_group);
                    }
                    if ui
                        .add(Button::new("↻").min_size(Vec2::new(30.0, 30.0)))
                        .clicked()
                    {
                        state.open_thread(&tid);
                    }
                });
            });
        });

    // Bottom composer (+ quick-reply chips on watch!)
    Panel::bottom("chat_composer")
        .frame(
            Frame::default()
                .fill(pal.surface)
                .stroke(Stroke::new(1.0, pal.border))
                .inner_margin(Margin {
                    left: dp.pad_x as i8,
                    right: dp.pad_x as i8,
                    top: 6,
                    bottom: dp.pad_bottom as i8,
                }),
        )
        .show_inside(ui, |ui| {
            if let Some(reply) = state.reply_to.clone() {
                ui.horizontal(|ui| {
                    let snippet: String = reply.text.chars().take(36).collect();
                    ui.label(
                        RichText::new(format!("Trả lời {}: {snippet}", reply.sender))
                            .size(dp.font_small)
                            .color(pal.accent),
                    );
                    if ui.small_button("✕").clicked() {
                        state.reply_to = None;
                    }
                });
            }

            if dp.is_watch {
                ScrollArea::horizontal()
                    .id_salt("watch_quick_replies")
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            for chip in ["Ok", "Đang bận", "Gọi lại sau", "👍", "❤️"] {
                                if ui
                                    .add(
                                        Button::new(
                                            RichText::new(chip)
                                                .size(dp.font_small)
                                                .color(pal.text),
                                        )
                                        .fill(pal.surface_alt)
                                        .min_size(Vec2::new(40.0, 28.0)),
                                    )
                                    .clicked()
                                {
                                    state.spawn_send_text(Some(chip.to_string()));
                                }
                            }
                        });
                    });
                ui.add_space(4.0);
            }

            ui.horizontal(|ui| {
                let send_w = if dp.is_watch { 52.0 } else { 68.0 };
                let input_w = (ui.available_width() - send_w - 8.0).max(60.0);
                let resp = ui.add_sized(
                    Vec2::new(input_w, dp.touch_h.min(38.0)),
                    TextEdit::singleline(&mut state.composer_text).hint_text("Nhập tin nhắn..."),
                );
                let enter_send =
                    resp.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter));
                if enter_send
                    || ui
                        .add(
                            Button::new(
                                RichText::new("Gửi")
                                    .size(dp.font_small)
                                    .color(Color32::WHITE),
                            )
                            .fill(pal.accent)
                            .min_size(Vec2::new(send_w, dp.touch_h.min(38.0))),
                        )
                        .clicked()
                {
                    state.spawn_send_text(None);
                }
            });
        });

    // Message list
    CentralPanel::default()
        .frame(Frame::default().fill(pal.bg).inner_margin(Margin::symmetric(
            dp.pad_x as i8,
            4,
        )))
        .show_inside(ui, |ui| {
            // Selected message action bar
            if let Some(act) = state.action_msg.clone() {
                card_frame(pal).show(ui, |ui| {
                    ui.horizontal_wrapped(|ui| {
                        for em in ["❤️", "👍", "😂", "😮", "😢", "😡"] {
                            if ui.small_button(em).clicked() {
                                state.spawn_react(&tid, &act, em);
                                state.action_msg = None;
                            }
                        }
                        if ui.small_button("Trả lời").clicked() {
                            state.reply_to = Some(act.clone());
                            state.action_msg = None;
                        }
                        if act.from_me && !act.recalled && ui.small_button("Thu hồi").clicked() {
                            state.spawn_recall(&tid, &act);
                            state.action_msg = None;
                        }
                        if ui.small_button("Xoá").clicked() {
                            state.spawn_delete_for_me(&tid, &act);
                            state.action_msg = None;
                        }
                        if ui.small_button("Đóng").clicked() {
                            state.action_msg = None;
                        }
                    });
                });
                ui.add_space(4.0);
            }

            // Collect photo URLs that need decoding after the scroll pass.
            let mut photos_to_fetch: Vec<String> = Vec::new();
            let mut clicked_msg: Option<MessageItem> = None;
            let mut voted_poll: Option<(i64, i64)> = None;
            let max_photo_px: u32 = if dp.is_watch { 240 } else { 640 };

            ScrollArea::vertical()
                .id_salt(("msgs", &tid))
                .auto_shrink([false, false])
                .stick_to_bottom(true)
                .show(ui, |ui| {
                    if !state.messages.is_empty() {
                        ui.vertical_centered(|ui| {
                            if ui.small_button("Tải tin cũ hơn").clicked() {
                                state.spawn_load_older();
                            }
                        });
                        ui.add_space(4.0);
                    }
                    if state.messages_loading && state.messages.is_empty() {
                        ui.vertical_centered(|ui| {
                            ui.spinner();
                        });
                    }

                    for m in &state.messages {
                        let align = if m.from_me {
                            Align::Max
                        } else {
                            Align::Min
                        };
                        ui.with_layout(Layout::top_down(align), |ui| {
                            let bubble_fill = if m.from_me {
                                pal.bubble_me
                            } else {
                                pal.bubble_them
                            };
                            let text_col = if m.from_me {
                                pal.bubble_me_text
                            } else {
                                pal.text
                            };
                            let resp = Frame::default()
                                .fill(bubble_fill)
                                .stroke(Stroke::new(1.0, pal.border))
                                .corner_radius(CornerRadius::same(12))
                                .inner_margin(Margin::symmetric(10, 7))
                                .show(ui, |ui| {
                                    ui.set_max_width(dp.bubble_max_w);
                                    if !m.from_me && is_group && !m.sender.is_empty() {
                                        ui.label(
                                            RichText::new(&m.sender)
                                                .size(dp.font_small - 1.0)
                                                .strong()
                                                .color(pal.accent),
                                        );
                                    }
                                    if let Some(q) = &m.quote {
                                        Frame::default()
                                            .fill(pal.surface_alt)
                                            .corner_radius(CornerRadius::same(6))
                                            .inner_margin(Margin::symmetric(6, 4))
                                            .show(ui, |ui| {
                                                let qtxt = if q.author.is_empty() {
                                                    q.msg.clone()
                                                } else {
                                                    format!("{}: {}", q.author, q.msg)
                                                };
                                                ui.label(
                                                    RichText::new(qtxt)
                                                        .size(dp.font_small - 1.0)
                                                        .color(pal.text_muted),
                                                );
                                            });
                                    }
                                    if !m.photo_url.is_empty() {
                                        if let Some(tex) = state.textures.get(&m.photo_url) {
                                            let sz = tex.size_vec2();
                                            let max_w = (dp.bubble_max_w - 20.0).max(80.0);
                                            let scale = (max_w / sz.x.max(1.0)).min(1.0);
                                            ui.add(
                                                egui::Image::from_texture((
                                                    tex.id(),
                                                    sz * scale,
                                                ))
                                                .corner_radius(CornerRadius::same(8)),
                                            );
                                        } else {
                                            photos_to_fetch.push(m.photo_url.clone());
                                            ui.label(
                                                RichText::new("🖼 Đang tải ảnh...")
                                                    .size(dp.font_small)
                                                    .color(text_col),
                                            );
                                        }
                                    }
                                    if !m.file_name.is_empty() {
                                        ui.label(
                                            RichText::new(format!("📎 {}", m.file_name))
                                                .size(dp.font_body)
                                                .color(text_col),
                                        );
                                    }
                                    if !m.text.is_empty() {
                                        ui.label(
                                            RichText::new(&m.text)
                                                .size(dp.font_body)
                                                .color(text_col),
                                        );
                                    }
                                    if let Some(pid) = m.poll_id {
                                        if !m.poll_question.is_empty() {
                                            ui.label(
                                                RichText::new(format!("📊 {}", m.poll_question))
                                                    .size(dp.font_body)
                                                    .strong()
                                                    .color(text_col),
                                            );
                                        }
                                        for (oid, label, votes, voted) in &m.poll_options {
                                            let mark = if *voted { "✓ " } else { "" };
                                            if ui
                                                .small_button(format!("{mark}{label} ({votes})"))
                                                .clicked()
                                            {
                                                voted_poll = Some((pid, *oid));
                                            }
                                        }
                                    }
                                    ui.horizontal(|ui| {
                                        if !m.reactions.is_empty() {
                                            let summary: String = m
                                                .reactions
                                                .iter()
                                                .map(|r| format!("{}{}", r.icon, r.count))
                                                .collect::<Vec<_>>()
                                                .join(" ");
                                            ui.label(
                                                RichText::new(summary)
                                                    .size(dp.font_small - 1.0)
                                                    .color(text_col),
                                            );
                                        }
                                        let ts = format_short_time(m.ts);
                                        if !ts.is_empty() {
                                            ui.label(
                                                RichText::new(ts)
                                                    .size(dp.font_small - 2.0)
                                                    .color(if m.from_me {
                                                        pal.bubble_me_text
                                                    } else {
                                                        pal.text_muted
                                                    }),
                                            );
                                        }
                                    });
                                })
                                .response
                                .interact(egui::Sense::click());
                            if resp.clicked() {
                                clicked_msg = Some(m.clone());
                            }
                        });
                        ui.add_space(4.0);
                    }
                });

            for url in photos_to_fetch {
                state.spawn_photo_decode(&url, max_photo_px);
            }
            if let Some(m) = clicked_msg {
                state.action_msg = Some(m);
            }
            if let Some((pid, oid)) = voted_poll {
                state.spawn_vote_poll(&tid, pid, oid);
            }
        });
}

fn render_contacts(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    ui.horizontal(|ui| {
        let search_w = (ui.available_width() - 42.0).max(60.0);
        ui.add_sized(
            Vec2::new(search_w, 32.0),
            TextEdit::singleline(&mut state.friends_filter).hint_text("Tìm bạn bè..."),
        );
        if ui
            .add(Button::new("↻").min_size(Vec2::new(34.0, 32.0)))
            .clicked()
        {
            state.spawn_load_friends(true);
        }
    });
    if state.friends_loading {
        ui.spinner();
    }
    ui.add_space(4.0);

    let filter = state.friends_filter.trim().to_ascii_lowercase();
    let mut open_uid: Option<String> = None;
    let mut call_target: Option<(String, String)> = None;

    ScrollArea::vertical()
        .id_salt("friends_scroll")
        .auto_shrink([false, false])
        .show(ui, |ui| {
            for f in &state.friends {
                if !filter.is_empty() && !f.name.to_ascii_lowercase().contains(&filter) {
                    continue;
                }
                card_frame(pal).show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let dot = if f.online { "🟢 " } else { "" };
                        ui.label(
                            RichText::new(format!("{dot}{}", f.name))
                                .size(dp.font_body)
                                .color(pal.text),
                        );
                        ui.with_layout(Layout::right_to_left(Align::Center), |ui| {
                            if ui.small_button("📞").clicked() {
                                call_target = Some((f.uid.clone(), f.name.clone()));
                            }
                            if ui.small_button("Chat").clicked() {
                                open_uid = Some(f.uid.clone());
                            }
                        });
                    });
                });
                ui.add_space(4.0);
            }
        });

    if let Some(uid) = open_uid {
        state.active_tab = MainTab::Chats;
        state.open_thread(&uid);
    }
    if let Some((uid, name)) = call_target {
        state.spawn_call_invite(&uid, &name, false);
    }
}

fn render_settings(state: &mut AndroidAppState, ui: &mut Ui, dp: &DisplayProfile, pal: &Palette) {
    ScrollArea::vertical()
        .id_salt("settings_scroll")
        .auto_shrink([false, false])
        .show(ui, |ui| {
            card_frame(pal).show(ui, |ui| {
                ui.label(
                    RichText::new("Tài khoản")
                        .size(dp.font_body)
                        .strong()
                        .color(pal.text),
                );
                let display_name = if state.me_name.is_empty() {
                    "Đã đăng nhập"
                } else {
                    &state.me_name
                };
                ui.label(
                    RichText::new(format!("{display_name} ({})", state.me_uid))
                        .size(dp.font_small)
                        .color(pal.text_muted),
                );
                if !state.me_phone.is_empty() {
                    ui.label(
                        RichText::new(&state.me_phone)
                            .size(dp.font_small)
                            .color(pal.text_muted),
                    );
                }
            });
            ui.add_space(6.0);

            card_frame(pal).show(ui, |ui| {
                ui.label(
                    RichText::new("Đồng bộ tin nhắn")
                        .size(dp.font_body)
                        .strong()
                        .color(pal.text),
                );
                if !state.sync_status.is_empty() {
                    ui.label(
                        RichText::new(format!(
                            "{} ({} tin)",
                            state.sync_status, state.sync_messages
                        ))
                        .size(dp.font_small)
                        .color(pal.text_muted),
                    );
                }
                ui.horizontal_wrapped(|ui| {
                    if state.sync_running {
                        if ui.button("Dừng đồng bộ").clicked() {
                            state.spawn_sync_cancel();
                        }
                    } else {
                        if ui.button("Đồng bộ nhanh").clicked() {
                            state.spawn_sync(false);
                        }
                        if ui.button("Đồng bộ toàn bộ").clicked() {
                            state.spawn_sync(true);
                        }
                    }
                });
            });
            ui.add_space(6.0);

            card_frame(pal).show(ui, |ui| {
                ui.label(
                    RichText::new("Tối ưu Android & Đồng hồ")
                        .size(dp.font_body)
                        .strong()
                        .color(pal.text),
                );
                ui.checkbox(&mut state.dark_mode, "Nền tối OLED tiết kiệm pin");
                ui.checkbox(&mut state.show_hidden, "Hiện hội thoại đã ẩn");

                ui.horizontal_wrapped(|ui| {
                    ui.label(RichText::new("Giao diện:").size(dp.font_small));
                    ui.selectable_value(&mut state.watch_pref, WatchModePref::Auto, "Tự động");
                    ui.selectable_value(
                        &mut state.watch_pref,
                        WatchModePref::AlwaysWatch,
                        "Đồng hồ",
                    );
                    ui.selectable_value(
                        &mut state.watch_pref,
                        WatchModePref::AlwaysPhone,
                        "Điện thoại",
                    );
                });

                ui.horizontal_wrapped(|ui| {
                    ui.label(RichText::new("Lề màn hình tròn:").size(dp.font_small));
                    ui.selectable_value(&mut state.round_pref, RoundInsetPref::Auto, "Tự động");
                    ui.selectable_value(&mut state.round_pref, RoundInsetPref::On, "Bật");
                    ui.selectable_value(&mut state.round_pref, RoundInsetPref::Off, "Tắt");
                });

                if ui.button("Giải phóng bộ nhớ ảnh").clicked() {
                    state.textures.clear();
                    state.core.db.shrink_memory();
                    state.toast = Some(("Đã giải phóng RAM".into(), std::time::Instant::now()));
                }
            });
            ui.add_space(8.0);

            ui.horizontal_wrapped(|ui| {
                if ui
                    .add(
                        Button::new(
                            RichText::new("Đăng xuất")
                                .size(dp.font_body)
                                .color(Color32::WHITE),
                        )
                        .fill(pal.danger)
                        .min_size(Vec2::new(110.0, dp.touch_h)),
                    )
                    .clicked()
                {
                    state.spawn_logout(false);
                }
                if ui
                    .add(
                        Button::new(
                            RichText::new("Đăng xuất & Xoá dữ liệu")
                                .size(dp.font_small)
                                .color(Color32::WHITE),
                        )
                        .fill(pal.danger)
                        .min_size(Vec2::new(140.0, dp.touch_h)),
                    )
                    .clicked()
                {
                    state.spawn_logout(true);
                }
            });
        });
}
