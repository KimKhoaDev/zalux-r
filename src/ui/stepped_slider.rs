//! Các nấc cách đều trên thanh kéo, kể cả khi giá trị không cách đều (vd. 0, 4, 8, 16).
use super::icons::{icon, IconKind};
use super::theme::Palette;
use crate::i18n::{t, Lang};
use gpui::prelude::*;
use gpui::{div, px, App, Context, ElementId, Entity, Subscription, Window};
use gpui_component::slider::{Slider, SliderEvent, SliderState};
use std::rc::Rc;

struct Binding {
    slider: Entity<SliderState>,
    _subscription: Subscription,
}

type OnChange = Rc<dyn Fn(i16, &mut App)>;

/// Dùng id riêng cho mỗi nguồn giá trị. Đổi id khi thay đối tượng đang chỉnh.
#[derive(IntoElement)]
pub struct SteppedSlider {
    pub id: ElementId,
    pub label: &'static str,
    pub steps: &'static [i16],
    pub value: i16,
    pub default: i16,
    pub format: fn(i16, Lang) -> String,
    pub on_change: OnChange,
    pub release_only: bool,
    pub disabled: bool,
    pub pal: Palette,
    pub lang: Lang,
}

fn nearest(steps: &[i16], value: i16) -> usize {
    steps
        .iter()
        .enumerate()
        .min_by_key(|(_, v)| v.abs_diff(value))
        .map_or(0, |(i, _)| i)
}

impl RenderOnce for SteppedSlider {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let Self {
            id,
            label,
            steps,
            value,
            default,
            format,
            on_change,
            release_only,
            disabled,
            pal,
            lang,
        } = self;
        if steps.len() < 2 {
            return div().into_any_element();
        }
        let binding = window.use_keyed_state(id.clone(), cx, |_, cx: &mut Context<Binding>| {
            let slider = cx.new(|_| {
                SliderState::new()
                    .min(0.)
                    .max((steps.len() - 1) as f32)
                    .step(1.)
                    .default_value(nearest(steps, value) as f32)
            });
            let changed = on_change.clone();
            let subscription = cx.subscribe(&slider, move |_, _, event: &SliderEvent, cx| {
                match event {
                    SliderEvent::Change(v) if !release_only => changed(steps[v.end() as usize], cx),
                    SliderEvent::Release(v) if release_only => changed(steps[v.end() as usize], cx),
                    _ => {}
                }
                cx.notify();
            });
            Binding {
                slider,
                _subscription: subscription,
            }
        });
        let slider = binding.read(cx).slider.clone();
        let idx = slider.read(cx).value().end() as usize;
        let reset = nearest(steps, default);
        let can_reset = !disabled && idx != reset;
        div()
            .id(id)
            .w_full()
            .flex()
            .items_center()
            .gap(px(10.))
            .child(div().w(px(78.)).child(label))
            .child(
                div().flex_1().min_w_0().child(
                    Slider::new(&slider)
                        .disabled(disabled)
                        .accessibility_label(label)
                        .bg(pal.accent),
                ),
            )
            .child(
                div()
                    .w(px(52.))
                    .text_right()
                    .text_color(pal.text2)
                    .child(format(steps[idx], lang)),
            )
            .child(
                div()
                    .id("reset")
                    .size(px(28.))
                    .flex()
                    .items_center()
                    .justify_center()
                    .rounded(px(7.))
                    .aria_label(t(lang, "Đặt lại", "Reset"))
                    .when(can_reset, |d| {
                        d.cursor_pointer()
                            .hover(move |h| h.bg(pal.surface2))
                            .on_click(move |_, window, cx| {
                                slider.update(cx, |s, cx| s.set_value(reset as f32, window, cx));
                                on_change(steps[reset], cx);
                            })
                    })
                    .child(icon(
                        IconKind::Refresh,
                        14.,
                        if can_reset { pal.accent_fg } else { pal.faint },
                    )),
            )
            .into_any_element()
    }
}

#[cfg(test)]
mod tests {
    use super::nearest;
    #[test]
    fn steps_cover_uneven_ranges_and_defaults() {
        let steps = [0, 4, 8, 16];
        assert_eq!(nearest(&steps, -1), 0);
        assert_eq!(nearest(&steps, 7), 2);
        assert_eq!(nearest(&steps, 16), 3);
        assert_eq!(nearest(&steps, 17), 3);
        assert_eq!(nearest(&[-50, -25, 0, 25, 50], 0), 2);
        assert_eq!(nearest(&[80, 90, 100, 110, 120, 140, 160], 100), 2);
    }
}
