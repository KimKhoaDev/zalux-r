//! Native Rust Android frontend for Zalux Rush (Android 7+ smartphones & smartwatches).

pub mod state;
pub mod theme;
pub mod ui;

use std::path::PathBuf;

use eframe::egui;

use crate::state::AndroidAppState;
use crate::theme::{apply_visuals, install_fonts, DisplayProfile, Palette};

pub struct ZaluxAndroidApp {
    state: Result<AndroidAppState, String>,
    last_dark: Option<bool>,
}

impl ZaluxAndroidApp {
    pub fn new(cc: &eframe::CreationContext<'_>, data_dir: PathBuf) -> Self {
        install_fonts(&cc.egui_ctx);
        let state = AndroidAppState::new(data_dir, cc.egui_ctx.clone());
        Self {
            state,
            last_dark: None,
        }
    }
}

impl eframe::App for ZaluxAndroidApp {
    fn ui(&mut self, ui: &mut egui::Ui, _frame: &mut eframe::Frame) {
        let rect = ui.available_rect_before_wrap();
        match &mut self.state {
            Ok(state) => {
                let dp = DisplayProfile::compute(rect, state.watch_pref, state.round_pref);
                state.drain_updates(dp.is_watch);

                let pal = if state.dark_mode {
                    Palette::oled_dark()
                } else {
                    Palette::light()
                };
                if self.last_dark != Some(state.dark_mode) {
                    apply_visuals(ui.ctx(), state.dark_mode, &pal);
                    self.last_dark = Some(state.dark_mode);
                }

                ui::render_app(state, ui, &dp, &pal);
            }
            Err(err) => {
                let pal = Palette::oled_dark();
                apply_visuals(ui.ctx(), true, &pal);
                egui::CentralPanel::default()
                    .frame(egui::Frame::default().fill(pal.bg))
                    .show_inside(ui, |ui| {
                        ui.centered_and_justified(|ui| {
                            ui.label(
                                egui::RichText::new(format!("Lỗi khởi tạo Zalux:\n{err}"))
                                    .color(pal.danger),
                            );
                        });
                    });
            }
        }
    }
}

#[cfg(target_os = "android")]
#[no_mangle]
pub fn android_main(app: winit::platform::android::activity::AndroidApp) {
    android_logger::init_once(
        android_logger::Config::default()
            .with_max_level(log::LevelFilter::Info)
            .with_tag("Zalux"),
    );

    let data_dir = app
        .internal_data_path()
        .unwrap_or_else(|| PathBuf::from("/data/local/tmp/zalux-r"));

    let options = eframe::NativeOptions {
        android_app: Some(app),
        renderer: eframe::Renderer::Glow,
        ..Default::default()
    };

    if let Err(e) = eframe::run_native(
        "Zalux",
        options,
        Box::new(move |cc| Ok(Box::new(ZaluxAndroidApp::new(cc, data_dir)))),
    ) {
        log::error!("Zalux eframe exit error: {e}");
    }
}
