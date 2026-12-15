//! Các nấc cách đều trên thanh kéo, kể cả khi giá trị không cách đều (vd. 0, 4, 8, 16).
mod track;
use super::icons::{icon, IconKind};
use super::theme::Palette;
use crate::i18n::{t, Lang};
use gpui::prelude::*;
use gpui::{
    canvas, div, px, App, Context, ElementId, Entity, FontFeatures, FontWeight, Subscription,
    Window,
};
use gpui_component::slider::{Slider, SliderEvent, SliderState};
use std::rc::Rc;
pub use track::Scale;

struct Binding {
    slider: Entity<SliderState>,
    last_value: i16,
    on_change: OnChange,
    _subscription: Subscription,
}

type OnChange = Rc<dyn Fn(i16, &mut App)>;

/// Dùng id riêng cho mỗi nguồn giá trị. Đổi id khi thay đối tượng đang chỉnh.
#[derive(IntoElement)]
pub struct SteppedSlider {
    pub id: ElementId,
    pub label: &'static str,
    pub scale: Scale,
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

fn index(position: f32, steps: &[i16]) -> usize {
    position.round().clamp(0., (steps.len() - 1) as f32) as usize
}

impl RenderOnce for SteppedSlider {
    fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
        let Self {
            id,
            label,
            steps,
            scale,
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
            let subscription = cx.subscribe(&slider, move |binding, _, event: &SliderEvent, cx| {
                let v = match event {
                    SliderEvent::Change(v) if !release_only => Some(v),
                    SliderEvent::Release(v) if release_only => Some(v),
                    _ => None,
                };
                if let Some(v) = v {
                    (binding.on_change)(steps[index(v.end(), steps)], cx);
                }
                cx.notify();
            });
            Binding {
                slider,
                last_value: value,
                on_change: on_change.clone(),
                _subscription: subscription,
            }
        });
        // Chỉ đồng bộ prop mới. Trong lúc kéo, giá trị chờ Release khác prop là hợp lệ.
        let slider = binding.update(cx, |binding, cx| {
            binding.on_change = on_change.clone();
            if binding.last_value != value {
                binding.last_value = value;
                let target = nearest(steps, value);
                if index(binding.slider.read(cx).value().end(), steps) != target {
                    binding
                        .slider
                        .update(cx, |s, cx| s.set_value(target as f32, window, cx));
                }
            }
            binding.slider.clone()
        });
        let idx = index(slider.read(cx).value().end(), steps);
        let reset = nearest(steps, default);
        let can_reset = !disabled && idx != reset;
        let track = track::Track {
            scale,
            last: steps.len() - 1,
            default: reset,
            selected: idx,
        };
        div()
            .id(id)
            .w_full()
            .flex()
            .items_center()
            .h(px(44.))
            .px(px(12.))
            .gap(px(8.))
            .child(div().w(px(74.)).flex_shrink_0().child(label))
            .child(
                div().flex_1().min_w_0().px(px(10.)).child(
                    div()
                        .relative()
                        .w_full()
                        .flex()
                        .items_center()
                        // Giữ hitbox, kéo, bàn phím và trợ năng của Slider gốc.
                        .child(
                            Slider::new(&slider)
                                .disabled(disabled)
                                .accessibility_label(label)
                                .opacity(0.),
                        )
                        .child(
                            canvas(
                                |_, _, _| (),
                                move |bounds, _, window, _| track.paint(bounds, pal, window),
                            )
                            .absolute()
                            .left_0()
                            .top_0()
                            .size_full(),
                        ),
                ),
            )
            .child(
                div()
                    .w(px(56.))
                    .h(px(24.))
                    .flex_shrink_0()
                    .flex()
                    .items_center()
                    .justify_center()
                    .rounded(px(7.))
                    .bg(pal.surface)
                    .border_1()
                    .border_color(pal.border)
                    .text_size(px(12.))
                    .font_weight(FontWeight::SEMIBOLD)
                    .font_features(FontFeatures(vec![("tnum".into(), 1)].into()))
                    .text_color(pal.accent_fg)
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
                    .opacity(if can_reset { 1. } else { 0.26 })
                    .aria_label(t(lang, "Đặt lại", "Reset"))
                    .when(can_reset, |d| {
                        d.cursor_pointer()
                            .hover(move |h| h.bg(pal.hover_subtle))
                            .on_click(move |_, window, cx| {
                                slider.update(cx, |s, cx| s.set_value(reset as f32, window, cx));
                                on_change(steps[reset], cx);
                            })
                    })
                    .child(icon(IconKind::Refresh, 14., pal.text2)),
            )
            .into_any_element()
    }
}

#[cfg(test)]
mod tests {
    use super::{index, nearest};
    #[test]
    fn clamps_rounded_slider_positions() {
        let steps = [0, 4, 8, 16];
        assert_eq!(index(-0.9, &steps), 0);
        assert_eq!(index(1.999, &steps), 2);
        assert_eq!(index(4.2, &steps), 3);
    }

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
