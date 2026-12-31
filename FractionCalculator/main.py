from fractions import Fraction
import json
import os

from kivy.app import App
from kivy.core.window import Window
from kivy.metrics import dp
from kivy.graphics import Color, RoundedRectangle
from kivy.utils import get_color_from_hex
from kivy.uix.boxlayout import BoxLayout
from kivy.uix.gridlayout import GridLayout
from kivy.uix.scrollview import ScrollView
from kivy.uix.label import Label
from kivy.uix.textinput import TextInput
from kivy.uix.button import Button
from kivy.uix.popup import Popup

from calc_engine import (
    evaluate_fraction, evaluate_fraction_chain,
    evaluate_numeric_expression, decimal_text,
)

BG = "#10131A"
PANEL = "#191F2B"
FIELD = "#252D3B"
ACCENT = "#9385FF"
TEXT = "#F4F5FA"
MUTED = "#A3ADBD"
GREEN = "#53CFA0"
RED = "#E87583"
FONT_NAME = "NotoSansArabic.ttf"  # Bundled in the APK by the build workflow


def fa(value):
    value = str(value)
    try:
        import arabic_reshaper
        from bidi.algorithm import get_display
        return get_display(arabic_reshaper.reshape(value))
    except Exception:
        return value


def label(text, size=15, color=TEXT, **kwargs):
    return Label(text=fa(text), font_name=FONT_NAME, font_size=f"{size}sp",
                 color=get_color_from_hex(color), **kwargs)


class Panel(BoxLayout):
    def __init__(self, color=PANEL, radius=18, **kwargs):
        super().__init__(**kwargs)
        with self.canvas.before:
            Color(*get_color_from_hex(color))
            self.rect = RoundedRectangle(pos=self.pos, size=self.size,
                                         radius=[dp(radius)])
        self.bind(pos=self._sync, size=self._sync)

    def _sync(self, *_):
        self.rect.pos = self.pos
        self.rect.size = self.size


class FractionInput(Panel):
    def __init__(self, number, on_remove, on_edit, **kwargs):
        super().__init__(orientation="vertical", padding=dp(12),
                         spacing=dp(5), size_hint_y=None, height=dp(166),
                         **kwargs)
        self.on_edit = on_edit
        heading = BoxLayout(size_hint_y=None, height=dp(26))
        heading.add_widget(label(f"کسر {number}", 13, MUTED, halign="left"))
        if number > 1:
            remove = Button(text="×", size_hint=(None, None),
                            size=(dp(34), dp(28)), background_normal="",
                            background_color=get_color_from_hex(RED))
            remove.bind(on_release=lambda *_: on_remove(self))
            heading.add_widget(remove)
        self.add_widget(heading)

        self.numerator = self._entry("صورت")
        self.denominator = self._entry("مخرج")
        self.add_widget(self.numerator)
        self.add_widget(label("━━━━━━━━━━━━", 10, ACCENT,
                              size_hint_y=None, height=dp(8)))
        self.add_widget(self.denominator)
        self.numerator.bind(text=self._changed)
        self.denominator.bind(text=self._changed)

    def _entry(self, hint):
        return TextInput(
            text="1", hint_text=fa(hint), multiline=False, halign="center",
            font_name=FONT_NAME,
            size_hint_y=None, height=dp(42), font_size="20sp",
            background_normal="", background_active="",
            background_color=get_color_from_hex(FIELD),
            foreground_color=get_color_from_hex(TEXT),
            cursor_color=get_color_from_hex(ACCENT),
            padding=[dp(8), dp(8)],
        )

    def _changed(self, *_):
        self.on_edit()

    def value(self):
        return evaluate_fraction(self.numerator.text, self.denominator.text)


class FractionResult(Panel):
    def __init__(self, **kwargs):
        super().__init__(orientation="vertical", padding=dp(5),
                         spacing=dp(0), size_hint=(None, None),
                         size=(dp(150), dp(82)), color=FIELD, **kwargs)
        self.top = label("", 23)
        self.bottom = label("", 23)
        self.add_widget(self.top)
        self.add_widget(label("━━━━━━━━━━━━", 10, ACCENT,
                              size_hint_y=None, height=dp(8)))
        self.add_widget(self.bottom)

    def set_fraction(self, value):
        self.top.text = str(value.numerator)
        self.bottom.text = str(value.denominator)


class FractionCalculator(BoxLayout):
    OPS = ["+", "−", "×", "÷"]

    def __init__(self, **kwargs):
        super().__init__(orientation="vertical", padding=dp(14),
                         spacing=dp(10), **kwargs)
        self.cards = []
        self.operators = []
        self.history = []
        self._load_history()
        self.last_result = None
        self.show_decimal = False
        self.mode = "fraction"
        self._build()
        self.add_fraction()

    def _button(self, text, callback, color=FIELD, height=46):
        button = Button(text=fa(text), size_hint_y=None, height=dp(height),
                        background_normal="", background_down="",
                        background_color=get_color_from_hex(color),
                        color=get_color_from_hex(TEXT), font_name=FONT_NAME, font_size="15sp")
        button.bind(on_release=callback)
        return button

    def _build(self):
        header = BoxLayout(size_hint_y=None, height=dp(42), spacing=dp(8))
        header.add_widget(label("ماشین‌حساب", 22, halign="left"))
        self.mode_normal = self._button("عادی", lambda *_: self.switch_mode("normal"), FIELD, 38)
        self.mode_fraction = self._button("کسری", lambda *_: self.switch_mode("fraction"), ACCENT, 38)
        header.add_widget(self.mode_normal)
        header.add_widget(self.mode_fraction)
        self.add_widget(header)

        self.result_panel = Panel(orientation="vertical", padding=dp(10),
                                  spacing=dp(4), size_hint_y=None, height=dp(126))
        self.result_panel.add_widget(label("نتیجه", 12, MUTED, halign="left"))
        self.result_area = BoxLayout(orientation="vertical")
        self.result_text = label("—", 27)
        self.result_area.add_widget(self.result_text)
        self.result_panel.add_widget(self.result_area)
        self.result_hint = label("برای محاسبه، مساوی را بزن", 10, MUTED)
        self.result_panel.add_widget(self.result_hint)
        self.add_widget(self.result_panel)

        self.fraction_area = BoxLayout(orientation="vertical", spacing=dp(8),
                                       size_hint_y=1)
        self.scroll = ScrollView(do_scroll_x=False)
        self.stack = BoxLayout(orientation="vertical", spacing=dp(8),
                               padding=[0, dp(2), 0, dp(8)], size_hint_y=None)
        self.stack.bind(minimum_height=self.stack.setter("height"))
        self.scroll.add_widget(self.stack)
        self.fraction_area.add_widget(self.scroll)
        self.add_widget(self.fraction_area)

        self.normal_area = BoxLayout(orientation="vertical", spacing=dp(8),
                                     size_hint_y=None, height=0)
        self.normal_input = TextInput(
            hint_text=fa("مثلاً (12 + 8) ÷ 4"), multiline=False,
            font_name=FONT_NAME,
            size_hint_y=None, height=dp(58), font_size="20sp",
            background_normal="", background_active="",
            background_color=get_color_from_hex(FIELD),
            foreground_color=get_color_from_hex(TEXT),
            cursor_color=get_color_from_hex(ACCENT), padding=dp(12),
        )
        self.normal_input.bind(text=lambda *_: self.invalidate_result())
        self.normal_area.add_widget(self.normal_input)
        self.normal_area.add_widget(label("از پرانتز، توان و چهار عمل اصلی استفاده کن.", 11, MUTED))
        self.normal_area.opacity = 0
        self.normal_area.disabled = True
        self.add_widget(self.normal_area)

        # Calculator-style keypad shared by both modes.
        self.keypad = GridLayout(cols=4, spacing=dp(7),
                                 size_hint_y=None, height=dp(5 * 54 + 4 * 7))
        keys = [
            ("C", self.clear, RED), ("÷", lambda *_: self.insert_operator("÷"), ACCENT),
            ("×", lambda *_: self.insert_operator("×"), ACCENT), ("⌫", self.backspace, FIELD),
            ("7", lambda *_: self.insert_text("7"), FIELD),
            ("8", lambda *_: self.insert_text("8"), FIELD),
            ("9", lambda *_: self.insert_text("9"), FIELD),
            ("−", lambda *_: self.insert_operator("−"), ACCENT),
            ("4", lambda *_: self.insert_text("4"), FIELD),
            ("5", lambda *_: self.insert_text("5"), FIELD),
            ("6", lambda *_: self.insert_text("6"), FIELD),
            ("+", lambda *_: self.insert_operator("+"), ACCENT),
            ("1", lambda *_: self.insert_text("1"), FIELD),
            ("2", lambda *_: self.insert_text("2"), FIELD),
            ("3", lambda *_: self.insert_text("3"), FIELD),
            ("^", lambda *_: self.insert_text("**"), ACCENT),
            ("⅟", self.add_fraction, GREEN),
            ("0", lambda *_: self.insert_text("0"), FIELD),
            (".", lambda *_: self.insert_text("."), FIELD),
            ("=", self.calculate, GREEN),
        ]
        for caption, callback, color in keys:
            self.keypad.add_widget(self._button(caption, callback, color, 54))
        self.add_widget(self.keypad)

        footer = GridLayout(cols=2, spacing=dp(8),
                            size_hint_y=None, height=dp(42))
        footer.add_widget(self._button("تاریخچه", self.show_history, PANEL, 42))
        footer.add_widget(self._button("درباره", self.show_about, PANEL, 42))
        self.add_widget(footer)
        self.status = label("صورت و مخرج می‌توانند عبارت ریاضی باشند.", 10, MUTED)
        self.status.size_hint_y = None
        self.status.height = dp(20)
        self.add_widget(self.status)

    def _active_input(self):
        if self.mode == "normal":
            return self.normal_input
        for card in self.cards:
            if card.numerator.focus:
                return card.numerator
            if card.denominator.focus:
                return card.denominator
        return self.cards[-1].numerator if self.cards else None

    def insert_text(self, value):
        field = self._active_input()
        if field is None:
            return
        if field.text == "1" and not field.focus:
            field.text = ""
        field.insert_text(value)
        field.focus = True
        self.invalidate_result()

    def insert_operator(self, symbol):
        if self.mode == "normal":
            normal_symbol = {"×": "*", "÷": "/", "−": "-"}.get(symbol, symbol)
            self.normal_input.insert_text(" " + normal_symbol + " ")
            self.normal_input.focus = True
        elif len(self.operators) == 1:
            self.operators[0] = symbol
            self._refresh_stack()
        elif len(self.operators) > 1:
            self.operators[-1] = symbol
            self._refresh_stack()
        else:
            self.status.text = fa("برای عمل بین کسرها، دکمه ⅟ را بزن")
        self.invalidate_result()

    def backspace(self, *_):
        field = self._active_input()
        if field is None:
            return
        field.text = field.text[:-1]
        field.focus = True
        self.invalidate_result()

    def switch_mode(self, mode):
        self.mode = mode
        normal = mode == "normal"
        self.fraction_area.disabled = normal
        self.fraction_area.opacity = 0 if normal else 1
        self.fraction_area.size_hint_y = None if normal else 1
        self.fraction_area.height = 0 if normal else 1
        self.keypad.disabled = False
        self.normal_area.disabled = not normal
        self.normal_area.opacity = 1 if normal else 0
        self.normal_area.size_hint_y = 1 if normal else None
        self.normal_area.height = 0 if not normal else 1
        self.mode_normal.background_color = get_color_from_hex(ACCENT if normal else FIELD)
        self.mode_fraction.background_color = get_color_from_hex(ACCENT if not normal else FIELD)
        self.invalidate_result()
        self.status.text = fa("حالت عادی" if normal else "حالت کسر")

    def add_fraction(self, *_):
        card = FractionInput(len(self.cards) + 1, self.remove_fraction,
                             self.invalidate_result)
        self.cards.append(card)
        if len(self.cards) > 1:
            self.operators.append("+")
        self._refresh_stack()
        self.invalidate_result()

    def remove_fraction(self, card):
        if len(self.cards) <= 1:
            return
        index = self.cards.index(card)
        self.cards.pop(index)
        if index < len(self.operators):
            self.operators.pop(index)
        elif self.operators:
            self.operators.pop()
        self._refresh_stack()
        self.invalidate_result()

    def _refresh_stack(self):
        self.stack.clear_widgets()
        for index, card in enumerate(self.cards):
            self.stack.add_widget(card)
            if index < len(self.operators):
                op_button = self._button(
                    f"عملگر: {self.operators[index]}  (برای تغییر بزن)",
                    lambda _b, i=index: self.cycle_operator(i),
                    ACCENT, 36,
                )
                self.stack.add_widget(op_button)
        for index, card in enumerate(self.cards, 1):
            # Rebuild card heading label without changing input widgets.
            heading = card.children[-1] if card.children else None
            if isinstance(heading, BoxLayout) and heading.children:
                heading.children[-1].text = fa(f"کسر {index}")

    def cycle_operator(self, index):
        current = self.operators[index]
        self.operators[index] = self.OPS[(self.OPS.index(current) + 1) % len(self.OPS)]
        self._refresh_stack()
        self.invalidate_result()

    def set_all_operators(self, symbol):
        self.operators = [symbol] * max(0, len(self.cards) - 1)
        self._refresh_stack()
        self.invalidate_result()

    def invalidate_result(self, *_):
        self.last_result = None
        self.show_decimal = False
        self.result_area.clear_widgets()
        self.result_area.add_widget(label("—", 27))
        self.result_hint.text = fa("برای محاسبه، مساوی را بزن")

    def calculate(self, *_):
        try:
            if self.last_result is not None:
                self.show_decimal = not self.show_decimal
                self._render_result()
                return
            if self.mode == "normal":
                result = evaluate_numeric_expression(self.normal_input.text)
                expression = self.normal_input.text
            else:
                values = [card.value() for card in self.cards]
                result = evaluate_fraction_chain(values, self.operators)
                expression = self._fraction_expression()
            self.last_result = result
            self.show_decimal = False
            self.history.insert(0, (expression, result))
            self.history = self.history[:100]
            self._save_history()
            self._render_result()
        except Exception as exc:
            self.result_area.clear_widgets()
            self.result_area.add_widget(label("خطا", 22, RED))
            self.result_hint.text = fa(str(exc))
            self.status.text = fa("ورودی را بررسی کن")

    def _render_result(self):
        self.result_area.clear_widgets()
        value = self.last_result
        if self.show_decimal:
            self.result_area.add_widget(label(decimal_text(value), 27, GREEN))
            self.result_hint.text = fa("نمایش اعشاری • مساوی را برای نمایش کسری بزن")
        elif value.denominator == 1:
            self.result_area.add_widget(label(str(value.numerator), 27, GREEN))
            self.result_hint.text = fa("نتیجه عدد صحیح • مساوی دوباره: نمایش اعشاری")
        else:
            fraction = FractionResult()
            fraction.set_fraction(value)
            self.result_area.add_widget(fraction)
            self.result_hint.text = fa("نمایش کسری • مساوی دوباره: نمایش اعشاری")
        self.status.text = fa("محاسبه انجام شد")

    def _fraction_expression(self):
        parts = []
        for index, card in enumerate(self.cards):
            parts.append(f"({card.numerator.text})/({card.denominator.text})")
            if index < len(self.operators):
                parts.append(self.operators[index])
        return " ".join(parts)

    def clear(self, *_):
        self.cards.clear()
        self.operators.clear()
        self.stack.clear_widgets()
        self.normal_input.text = ""
        self.add_fraction()
        self.invalidate_result()
        self.status.text = fa("پاک شد")

    def _history_path(self):
        return os.path.join(App.get_running_app().user_data_dir, "history.json")

    def _load_history(self):
        try:
            with open(self._history_path(), "r", encoding="utf-8") as file:
                rows = json.load(file)
            self.history = [
                (row["expression"], Fraction(row["numerator"], row["denominator"]))
                for row in rows[:100]
            ]
        except (OSError, ValueError, KeyError, TypeError):
            self.history = []

    def _save_history(self):
        try:
            rows = [
                {"expression": expression,
                 "numerator": value.numerator,
                 "denominator": value.denominator}
                for expression, value in self.history[:100]
            ]
            with open(self._history_path(), "w", encoding="utf-8") as file:
                json.dump(rows, file, ensure_ascii=False, indent=2)
        except OSError:
            self.status.text = fa("ذخیره تاریخچه انجام نشد")

    def show_about(self, *_):
        content = BoxLayout(orientation="vertical", spacing=dp(12), padding=dp(18))
        content.add_widget(label("ماشین‌حساب", 24, ACCENT))
        content.add_widget(label("سازنده: ماشین‌حساب", 16))
        content.add_widget(label("نسخه 0.1.0", 13, MUTED))
        content.add_widget(label("محاسبات دقیق کسری و اعشاری", 13, MUTED))
        close = self._button("بستن", lambda *_: popup.dismiss(), ACCENT)
        content.add_widget(close)
        popup = Popup(title=fa("درباره برنامه"), title_font=FONT_NAME, content=content,
                      size_hint=(0.86, 0.48),
                      separator_color=get_color_from_hex(ACCENT))
        popup.open()

    def show_history(self, *_):
        content = BoxLayout(orientation="vertical", spacing=dp(8), padding=dp(12))
        if not self.history:
            content.add_widget(label("هنوز محاسبه‌ای ثبت نشده.", 15, MUTED))
        else:
            scroll = ScrollView()
            rows = BoxLayout(orientation="vertical", spacing=dp(8), size_hint_y=None)
            rows.bind(minimum_height=rows.setter("height"))
            for expression, value in self.history:
                answer = (str(value.numerator) if value.denominator == 1
                          else f"{value.numerator} / {value.denominator}")
                row = Panel(orientation="vertical", padding=dp(9),
                            spacing=dp(3), size_hint_y=None, height=dp(68),
                            color=FIELD)
                row.add_widget(label(expression, 11, MUTED, halign="left"))
                row.add_widget(label(answer, 17))
                rows.add_widget(row)
            scroll.add_widget(rows)
            content.add_widget(scroll)
        close = self._button("بستن", lambda *_: popup.dismiss(), ACCENT)
        content.add_widget(close)
        popup = Popup(title=fa("تاریخچه محاسبات"), title_font=FONT_NAME, content=content,
                      size_hint=(0.92, 0.76),
                      separator_color=get_color_from_hex(ACCENT))
        popup.open()


class FractionCalculatorApp(App):
    title = "ماشین‌حساب"

    def build(self):
        Window.clearcolor = get_color_from_hex(BG)
        return FractionCalculator()


if __name__ == "__main__":
    FractionCalculatorApp().run()
