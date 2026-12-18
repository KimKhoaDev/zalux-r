//! Adaptive theme, typography, and screen-geometry helpers for Android phones & smartwatches.

use std::sync::Arc;

use egui::{Color32, CornerRadius, FontData, FontDefinitions, FontFamily, Margin, Stroke, Visuals};

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum WatchModePref {
    #[default]
    Auto,
    AlwaysWatch,
    AlwaysPhone,
}

#[derive(Clone, Copy, PartialEq, Eq, Debug, Default)]
pub enum RoundInsetPref {
    #[default]
    Auto,
    On,
    Off,
}

/// Computed layout metrics for the current viewport size & user preferences.
#[derive(Clone, Copy, Debug)]
pub struct DisplayProfile {
    pub width: f32,
    pub height: f32,
    pub is_watch: bool,
    pub is_round_watch: bool,
    pub is_two_pane: bool,
    pub pad_x: f32,
    pub pad_top: f32,
    pub pad_bottom: f32,
    pub touch_h: f32,
    pub font_title: f32,
    pub font_body: f32,
    pub font_small: f32,
    pub bubble_max_w: f32,
}

impl DisplayProfile {
    pub fn compute(
        rect: egui::Rect,
        watch_pref: WatchModePref,
        round_pref: RoundInsetPref,
    ) -> Self {
        let width = rect.width().max(120.0);
        let height = rect.height().max(120.0);
        let min_dim = width.min(height);

        let is_watch = match watch_pref {
            WatchModePref::Auto => min_dim < 360.0,
            WatchModePref::AlwaysWatch => true,
            WatchModePref::AlwaysPhone => false,
        };
        let is_round_watch = match round_pref {
            RoundInsetPref::Auto => is_watch && (width - height).abs() < 48.0,
            RoundInsetPref::On => true,
            RoundInsetPref::Off => false,
        };
        let is_two_pane = !is_watch && width >= 640.0;

        let (pad_x, pad_top, pad_bottom) = if is_round_watch {
            // Circular watch dials clip corners: reserve ~10-12% horizontal and top/bottom safe padding.
            (
                (width * 0.11).clamp(14.0, 32.0),
                (height * 0.09).clamp(14.0, 28.0),
                (height * 0.09).clamp(14.0, 28.0),
            )
        } else if is_watch {
            (8.0, 6.0, 6.0)
        } else {
            (12.0, 8.0, 8.0)
        };

        let touch_h = if is_watch { 36.0 } else { 44.0 };
        let font_title = if is_watch { 14.5 } else { 18.0 };
        let font_body = if is_watch { 13.0 } else { 15.0 };
        let font_small = if is_watch { 11.0 } else { 12.5 };
        let content_w = (width - pad_x * 2.0).max(120.0);
        let bubble_max_w = if is_watch {
            (content_w * 0.86).max(100.0)
        } else if is_two_pane {
            (content_w * 0.45).clamp(240.0, 480.0)
        } else {
            (content_w * 0.78).min(420.0)
        };

        Self {
            width,
            height,
            is_watch,
            is_round_watch,
            is_two_pane,
            pad_x,
            pad_top,
            pad_bottom,
            touch_h,
            font_title,
            font_body,
            font_small,
            bubble_max_w,
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Palette {
    pub bg: Color32,
    pub surface: Color32,
    pub surface_alt: Color32,
    pub border: Color32,
    pub accent: Color32,
    pub accent_soft: Color32,
    pub text: Color32,
    pub text_muted: Color32,
    pub bubble_me: Color32,
    pub bubble_them: Color32,
    pub bubble_me_text: Color32,
    pub danger: Color32,
    pub success: Color32,
    pub unread: Color32,
}

impl Palette {
    /// OLED-friendly true dark palette (saves smartwatch & phone AMOLED battery).
    pub fn oled_dark() -> Self {
        Self {
            bg: Color32::from_rgb(8, 10, 14),
            surface: Color32::from_rgb(18, 22, 30),
            surface_alt: Color32::from_rgb(26, 32, 44),
            border: Color32::from_rgb(42, 50, 66),
            accent: Color32::from_rgb(0, 104, 255),
            accent_soft: Color32::from_rgb(22, 52, 98),
            text: Color32::from_rgb(240, 244, 250),
            text_muted: Color32::from_rgb(148, 160, 178),
            bubble_me: Color32::from_rgb(0, 96, 232),
            bubble_them: Color32::from_rgb(30, 36, 48),
            bubble_me_text: Color32::WHITE,
            danger: Color32::from_rgb(235, 77, 75),
            success: Color32::from_rgb(46, 204, 113),
            unread: Color32::from_rgb(239, 68, 68),
        }
    }

    pub fn light() -> Self {
        Self {
            bg: Color32::from_rgb(244, 247, 251),
            surface: Color32::WHITE,
            surface_alt: Color32::from_rgb(233, 240, 249),
            border: Color32::from_rgb(214, 222, 234),
            accent: Color32::from_rgb(0, 104, 255),
            accent_soft: Color32::from_rgb(218, 233, 255),
            text: Color32::from_rgb(20, 28, 40),
            text_muted: Color32::from_rgb(100, 112, 130),
            bubble_me: Color32::from_rgb(213, 233, 255),
            bubble_them: Color32::WHITE,
            bubble_me_text: Color32::from_rgb(18, 28, 44),
            danger: Color32::from_rgb(214, 48, 49),
            success: Color32::from_rgb(22, 163, 74),
            unread: Color32::from_rgb(220, 38, 38),
        }
    }
}

pub fn install_fonts(ctx: &egui::Context) {
    let mut fonts = FontDefinitions::default();
    fonts.font_data.insert(
        "be_vietnam".to_owned(),
        Arc::new(FontData::from_static(include_bytes!(
            "../../../assets/fonts/BeVietnamPro-Regular.ttf"
        ))),
    );
    fonts
        .families
        .entry(FontFamily::Proportional)
        .or_default()
        .insert(0, "be_vietnam".to_owned());
    ctx.set_fonts(fonts);
}

pub fn apply_visuals(ctx: &egui::Context, dark_mode: bool, pal: &Palette) {
    let mut visuals = if dark_mode {
        Visuals::dark()
    } else {
        Visuals::light()
    };
    visuals.panel_fill = pal.bg;
    visuals.window_fill = pal.surface;
    visuals.extreme_bg_color = pal.surface;
    visuals.faint_bg_color = pal.surface_alt;
    visuals.widgets.noninteractive.bg_fill = pal.surface;
    visuals.widgets.noninteractive.fg_stroke = Stroke::new(1.0, pal.text);
    visuals.widgets.inactive.bg_fill = pal.surface_alt;
    visuals.widgets.inactive.fg_stroke = Stroke::new(1.0, pal.text);
    visuals.widgets.inactive.corner_radius = CornerRadius::same(10);
    visuals.widgets.hovered.bg_fill = pal.accent_soft;
    visuals.widgets.hovered.corner_radius = CornerRadius::same(10);
    visuals.widgets.active.bg_fill = pal.accent;
    visuals.widgets.active.corner_radius = CornerRadius::same(10);
    visuals.selection.bg_fill = pal.accent;
    ctx.set_visuals(visuals);
}

pub fn card_frame(pal: &Palette) -> egui::Frame {
    egui::Frame::default()
        .fill(pal.surface)
        .stroke(Stroke::new(1.0, pal.border))
        .corner_radius(CornerRadius::same(12))
        .inner_margin(Margin::symmetric(10, 8))
}
