//! UI dimensions use design pixels. GPUI supplies viewport and pointer coordinates
//! in window pixels, already adjusted for the monitor's DPI.
use std::cell::Cell;

use gpui::{size, App, Entity, InputPreference, Keystroke, Pixels, PlatformDisplay, Size};

use crate::app::{AppEvent, AppStore};
use crate::system::{window_state::ShellSettings, SystemManager};

thread_local! {
    // All Zalux windows render on the same GPUI thread.
    static SCALE: Cell<f32> = const { Cell::new(1.0) };
}

pub fn px(value: f32) -> Pixels {
    gpui::px(value * SCALE.get())
}

pub fn logical(value: Pixels) -> f32 {
    f32::from(value) / SCALE.get()
}

/// Only for windows sized to their content. Saved desktop geometry is already
/// in window pixels and must never be multiplied again on restore.
pub fn window_size(w: f64, h: f64, display: Option<&dyn PlatformDisplay>) -> Size<Pixels> {
    let desired = size(px(w as f32), px(h as f32));
    match display {
        Some(display) => desired.min(&display.visible_bounds().size),
        None => desired,
    }
}

#[derive(Clone, Copy)]
pub enum Zoom {
    In,
    Out,
    Reset,
}

impl Zoom {
    fn shortcut(key: &Keystroke) -> Option<Self> {
        let mods = key.modifiers;
        if !(mods.control || mods.platform) || mods.alt {
            return None;
        }
        match key.key.as_str() {
            "+" | "=" | "add" => Some(Self::In),
            "-" | "_" | "subtract" => Some(Self::Out),
            "0" if !mods.shift => Some(Self::Reset),
            _ => None,
        }
    }

    fn percent(self, current: u16) -> u16 {
        match self {
            Self::In => (current + 10).min(ShellSettings::ZOOM_MAX),
            Self::Out => (current - 10).max(ShellSettings::ZOOM_MIN),
            Self::Reset => 100,
        }
    }

    pub fn apply(self, store: &Entity<AppStore>, cx: &mut App) {
        let current = store.read(cx).shell_settings.ui_zoom;
        let percent = self.percent(current);
        if current == percent {
            return;
        }
        SystemManager::update_shell_settings(serde_json::json!({ "ui_zoom": percent }));
        SCALE.set(percent as f32 / 100.0);
        let theme = store.update(cx, |s, cx| {
            s.shell_settings.ui_zoom = percent;
            cx.emit(AppEvent::ZoomChanged);
            cx.notify();
            s.shell_settings.theme.clone()
        });
        super::theme::sync_gpui_component_theme(&theme, None, cx);
    }
}

pub fn init(store: Entity<AppStore>, cx: &mut App) {
    SCALE.set(store.read(cx).shell_settings.ui_zoom as f32 / 100.0);
    cx.intercept_keystrokes(move |event, window, cx| {
        if event.input_preference == InputPreference::CharacterInput {
            return;
        }
        if let Some(zoom) = Zoom::shortcut(&event.keystroke) {
            cx.stop_propagation();
            window.prevent_default();
            zoom.apply(&store, cx);
        }
    })
    .detach();
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn shortcuts_leave_unmodified_keys_and_altgr_for_text_or_photos() {
        let mut key = Keystroke::parse("ctrl-=").unwrap();
        assert!(matches!(Zoom::shortcut(&key), Some(Zoom::In)));
        key.modifiers.alt = true;
        assert!(Zoom::shortcut(&key).is_none());
        key.modifiers = Default::default();
        assert!(Zoom::shortcut(&key).is_none());
        key.modifiers.platform = true;
        key.key = "0".into();
        assert!(matches!(Zoom::shortcut(&key), Some(Zoom::Reset)));
    }

    #[test]
    fn zoom_scales_layout_and_inverts_pointer_coordinates() {
        SCALE.set(1.5);
        assert_eq!(px(14.0), gpui::px(21.0));
        assert_eq!(logical(gpui::px(900.0)), 600.0);
        assert_eq!(logical(px(25.0)), 25.0);
        SCALE.set(1.0);
    }

    #[test]
    fn zoom_steps_stop_at_limits_and_reset() {
        assert_eq!(Zoom::In.percent(100), 110);
        assert_eq!(Zoom::Out.percent(100), 90);
        assert_eq!(Zoom::In.percent(160), 160);
        assert_eq!(Zoom::Out.percent(80), 80);
        assert_eq!(Zoom::Reset.percent(140), 100);
    }
}
