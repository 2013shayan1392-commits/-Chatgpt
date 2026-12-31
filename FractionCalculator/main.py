from kivy.app import App
from kivy.metrics import dp
from kivy.core.window import Window
from kivy.uix.boxlayout import BoxLayout
from kivy.uix.gridlayout import GridLayout
from kivy.uix.scrollview import ScrollView
from kivy.uix.label import Label
from kivy.uix.textinput import TextInput
from kivy.uix.button import Button
from kivy.uix.widget import Widget
from kivy.graphics import Color, RoundedRectangle, Line
from kivy.utils import get_color_from_hex
from fractions import Fraction

from calc_engine import (
    evaluate_fraction, evaluate_fraction_chain, decimal_text
)

BG = "#10131A"
PANEL = "#191E29"
FIELD = "#222A38"
ACCENT = "#8B7CFF"
TEXT = "#F4F5FA"
MUTED = "#9AA4B5"
GREEN = "#62D6A4"
RED = "#FF7885"


def fa(text):
    try:
        import arabic_reshaper
        from bidi.algorithm import get_display
        return get_display(arabic_reshaper.reshape(str(text)))
    except Exception:
        return str(text)


class Surface(BoxLayout):
    def __init__(self, color=PANEL, radius=18, **kwargs):
        super().__init__(**kwargs)
        self._surface_color = get_color_from_hex(color)
        self._radius = dp(radius)
        with self.canvas.before:
            Color(*self._surface_color)
            self._rect = RoundedRectangle(pos=self.pos, size=self.size,
                                          radius=[self._radius])
        self.bind(pos=self._update_rect, size=self._update_rect)

    def _update_rect(self, *_):
        self._rect.pos = self.pos
        self._rect.size = self.size


class FractionCard(Surface):
    def __init__(self, number, remove_callback, **kwargs):
        super().__init__(orientation="vertical", padding=dp(12),
                         spacing=dp(8), size_hint_y=None, height=dp(174),
                         color=PANEL, **kwargs)
        top = BoxLayout(size_hint_y=None, height=dp(28))
        top.add_widget(Label(text=fa(f"کسر {number}"), color=get_color_from_hex(MUTED),
                             halign="right"))
        if number > 1:
            remove = Button(text="×", size_hint=(None, None), size=(dp(34), dp(30)),
                            background_normal="", background_color=(0.8, 0.25, 0.32, 1))
            remove.bind(on_release=lambda *_: remove_callback(self))
            top.add_widget(remove)
        self.add_widget(top)

        self.numerator = TextInput(text="1", hint_text=fa("صورت"),
                                   multiline=False, halign="center",
                                   font_size="22sp", size_hint_y=None,
                                   height=dp(48), background_normal="",
                                   background_active="", background_color=get_color_from_hex(FIELD),
                                   foreground_color=get_color_from_hex(TEXT),
                                   cursor_color=get_color_from_hex(ACCENT),
                                   padding=[dp(8), dp(10)])
        self.denominator = TextInput(text="1", hint_text=fa("مخرج"),
                                     multiline=False, halign="center",
                                     font_size="22sp", size_hint_y=None,
                                     height=dp(48), background_normal="",
                                     background_active="", background_color=get_color_from_hex(FIELD),
                                     foreground_color=get_color_from_hex(TEXT),
                                     cursor_color=get_color_from_hex(ACCENT),
                                     padding=[dp(8), dp(10)])
        self.add_widget(self.numerator)
        with self.canvas.after:
            Color(*get_color_from_hex(ACCENT))
            self._fraction_line = Line(points=[], width=1.4)
        self.bind(pos=self._draw_line, size=self._draw_line)
        self.add_widget(self.denominator)

    def _draw_line(self, *_):
        y = self.y + dp(82)
        self._fraction_line.points = [self.x + dp(14), y, self.right - dp(14), y]

    def value(self):
        return evaluate_fraction(self.numerator.text, self.denominator.text)


class FractionCalculator(BoxLayout):
    def __init__(self, **kwargs):
        super().__init__(orientation="vertical", padding=dp(16),
                         spacing=dp(12), **kwargs)
        self.fraction_cards = []
        self.operators = []
        self.history = []
        self.last_result = None
        self.show_decimal = False
        self._build()

    def _label(self, text, size=16, color=TEXT, **kwargs):
        return Label(text=fa(text), font_size=f"{size}sp",
                     color=get_color_from_hex(color), **kwargs)

    def _button(self, text, callback, color=FIELD, height=48):
        btn = Button(text=fa(text), size_hint_y=None, height=dp(height),
                     background_normal="", background_down="",
                     background_color=get_color_from_hex(color),
                     color=get_color_from_hex(TEXT), font_size="16sp")
        btn.bind(on_release=callback)
        return btn

    def _build(self):
        header = BoxLayout(size_hint_y=None, height=dp(42))
        header.add_widget(self._label("ماشین‌حساب", 23))
        header.add_widget(self._label("حالت کسر", 14, ACCENT))
        self.add_widget(header)

        self.result_panel = Surface(orientation="vertical", padding=dp(14),
                                    spacing=dp(5), size_hint_y=None, height=dp(112))
        self.result_panel.add_widget(self._label("نتیجه", 12, MUTED))
        self.result_label = self._label("—", 30)
        self.result_panel.add_widget(self.result_label)
        self.result_hint = self._label("برای محاسبه مساوی را بزن", 11, MUTED)
        self.result_panel.add_widget(self.result_hint)
        self.add_widget(self.result_panel)

        self.scroll = ScrollView(do_scroll_x=False)
        self.cards_box = BoxLayout(orientation="vertical", spacing=dp(10),
                                   padding=[0, dp(2), 0, dp(8)],
                                   size_hint_y=None)
        self.cards_box.bind(minimum_height=self.cards_box.setter("height"))
        self.scroll.add_widget(self.cards_box)
        self.add_widget(self.scroll)

        self.add_fraction()

        op_row = GridLayout(cols=4, spacing=dp(8), size_hint_y=None, height=dp(48))
        for symbol in ["+", "−", "×", "÷"]:
            op_row.add_widget(self._button(symbol, lambda _btn, s=symbol: self.set_operator(s),
                                           ACCENT if symbol == "+" else FIELD, 48))
        self.add_widget(op_row)

        actions = GridLayout(cols=2, spacing=dp(8), size_hint_y=None, height=dp(48))
        actions.add_widget(self._button("+ افزودن کسر", lambda *_: self.add_fraction(), PANEL))
        actions.add_widget(self._button("= محاسبه / تبدیل", self.calculate, GREEN))
        self.add_widget(actions)

        bottom = GridLayout(cols=2, spacing=dp(8), size_hint_y=None, height=dp(44))
        bottom.add_widget(self._button("پاک کردن", self.clear_all, PANEL))
        bottom.add_widget(self._button("تاریخچه", self.show_history, PANEL))
        self.add_widget(bottom)

        self.status = self._label("صورت و مخرج می‌توانند عبارت ریاضی باشند.", 11, MUTED)
        self.status.size_hint_y = None
        self.status.height = dp(24)
        self.add_widget(self.status)

    def add_fraction(self, *_):
        card = FractionCard(len(self.fraction_cards) + 1, self.remove_fraction)
        if self.fraction_cards:
            op_index = len(self.operators)
            op_label = self._label(self.operators[-1] if self.operators else "+", 18, ACCENT)
            op_label.size_hint_y = None
            op_label.height = dp(28)
            card.operator_label = op_label
            self.cards_box.add_widget(op_label)
        self.fraction_cards.append(card)
        self.cards_box.add_widget(card)
        self._renumber()
        self.invalidate_result()

    def remove_fraction(self, card):
        if len(self.fraction_cards) <= 1:
            return
        index = self.fraction_cards.index(card)
        self.cards_box.remove_widget(card)
        self.fraction_cards.remove(card)
        if index < len(self.operators):
            self.operators.pop(index)
        elif self.operators:
            self.operators.pop()
        self._renumber()
        self.invalidate_result()

    def _renumber(self):
        for index, card in enumerate(self.fraction_cards, 1):
            # Update the title label at the top of each card.
            if card.children:
                for child in card.children:
                    if isinstance(child, BoxLayout) and child.children:
                        child.children[-1].text = fa(f"کسر {index}")
                        break
        while len(self.operators) < len(self.fraction_cards) - 1:
            self.operators.append("+")
        self.operators = self.operators[:max(0, len(self.fraction_cards)-1)]

    def set_operator(self, symbol):
        if len(self.fraction_cards) < 2:
            self.add_fraction()
        self.operators = [symbol] * max(0, len(self.fraction_cards) - 1)
        for child in self.cards_box.children:
            if isinstance(child, Label):
                child.text = fa(symbol)
        self.invalidate_result()
        self.status.text = fa("عملگر بین کسرها: " + symbol)

    def invalidate_result(self, *_):
        self.last_result = None
        self.show_decimal = False
        self.result_label.text = "—"
        self.result_hint.text = fa("برای محاسبه مساوی را بزن")

    def calculate(self, *_):
        try:
            if self.last_result is not None:
                self.show_decimal = not self.show_decimal
                self._render_result()
                return
            values = [card.value() for card in self.fraction_cards]
            if len(values) == 1:
                result = values[0]
            else:
                result = evaluate_fraction_chain(values, self.operators)
            self.last_result = result
            self.show_decimal = False
            self.history.insert(0, (self._expression_text(), result))
            self.history = self.history[:50]
            self._render_result()
        except Exception as exc:
            self.result_label.text = fa("خطا")
            self.result_hint.text = fa(str(exc))
            self.status.text = fa("ورودی را بررسی کن")

    def _expression_text(self):
        parts = []
        for i, card in enumerate(self.fraction_cards):
            parts.append(f"({card.numerator.text})/({card.denominator.text})")
            if i < len(self.operators):
                parts.append(self.operators[i])
        return " ".join(parts)

    def _render_result(self):
        value = self.last_result
        if self.show_decimal:
            self.result_label.text = decimal_text(value) if value.denominator != 1 else str(value.numerator)
            self.result_hint.text = fa("نمایش اعشاری • برای برگشت به کسر دوباره مساوی را بزن")
        else:
            # A stacked fraction, not the text form 2/3.
            if value.denominator == 1:
                self.result_label.text = str(value.numerator)
                self.result_hint.text = fa("عدد صحیح")
            else:
                self.result_label.text = f"{value.numerator}\n―\n{value.denominator}"
                self.result_hint.text = fa("نمایش کسری • برای اعشاری دوباره مساوی را بزن")
        self.status.text = fa("محاسبه انجام شد")

    def clear_all(self, *_):
        self.cards_box.clear_widgets()
        self.fraction_cards.clear()
        self.operators.clear()
        self.last_result = None
        self.show_decimal = False
        self.add_fraction()
        self.result_label.text = "—"
        self.result_hint.text = fa("عبارت جدید را وارد کن")
        self.status.text = fa("پاک شد")

    def show_history(self, *_):
        from kivy.uix.popup import Popup
        content = BoxLayout(orientation="vertical", spacing=dp(8), padding=dp(12))
        if not self.history:
            content.add_widget(self._label("هنوز محاسبه‌ای ثبت نشده", 15, MUTED))
        else:
            scroll = ScrollView()
            rows = BoxLayout(orientation="vertical", spacing=dp(8), size_hint_y=None)
            rows.bind(minimum_height=rows.setter("height"))
            for expression, value in self.history:
                if value.denominator == 1:
                    answer = str(value.numerator)
                else:
                    answer = f"{value.numerator} / {value.denominator}"
                item = Surface(orientation="vertical", padding=dp(10),
                               size_hint_y=None, height=dp(66), color=FIELD)
                item.add_widget(self._label(expression, 12, MUTED))
                item.add_widget(self._label(answer, 18))
                rows.add_widget(item)
            scroll.add_widget(rows)
            content.add_widget(scroll)
        content.add_widget(self._button("بستن", lambda *_: popup.dismiss(), ACCENT))
        popup = Popup(title=fa("تاریخچه محاسبات"), content=content,
                      size_hint=(0.92, 0.75), separator_color=get_color_from_hex(ACCENT))
        popup.open()


class FractionCalculatorApp(App):
    title = "ماشین‌حساب کسری"

    def build(self):
        Window.clearcolor = get_color_from_hex(BG)
        return FractionCalculator()


if __name__ == "__main__":
    FractionCalculatorApp().run()
