"""Exact arithmetic engine for the Fraction Calculator."""
from fractions import Fraction
import ast
import operator as op

_BINOPS = {
    ast.Add: op.add,
    ast.Sub: op.sub,
    ast.Mult: op.mul,
    ast.Div: op.truediv,
    ast.Pow: op.pow,
}
_UNARY = {ast.UAdd: op.pos, ast.USub: op.neg}


def evaluate_numeric_expression(expression: str) -> Fraction:
    """Safely evaluate numeric expressions with exact rational arithmetic."""
    if not expression.strip():
        raise ValueError("عبارت خالی است")
    try:
        tree = ast.parse(expression, mode="eval")
    except SyntaxError as exc:
        raise ValueError("عبارت ریاضی معتبر نیست") from exc

    def visit(node):
        if isinstance(node, ast.Expression):
            return visit(node.body)
        if isinstance(node, ast.Constant) and type(node.value) in (int, float):
            return Fraction(str(node.value))
        if isinstance(node, ast.BinOp) and type(node.op) in _BINOPS:
            left, right = visit(node.left), visit(node.right)
            if isinstance(node.op, ast.Pow):
                if right.denominator != 1:
                    raise ValueError("توان باید عدد صحیح باشد")
                if abs(right.numerator) > 10000:
                    raise ValueError("توان بیش از حد بزرگ است")
            try:
                result = _BINOPS[type(node.op)](left, right)
            except ZeroDivisionError as exc:
                raise ValueError("تقسیم بر صفر مجاز نیست") from exc
            return result if isinstance(result, Fraction) else Fraction(result)
        if isinstance(node, ast.UnaryOp) and type(node.op) in _UNARY:
            return _UNARY[type(node.op)](visit(node.operand))
        raise ValueError("فقط عدد، پرانتز و عملگرهای + - * / ** مجازند")

    return visit(tree)


def evaluate_fraction(numerator: str, denominator: str) -> Fraction:
    top = evaluate_numeric_expression(numerator)
    bottom = evaluate_numeric_expression(denominator)
    if bottom == 0:
        raise ValueError("مخرج نمی‌تواند صفر باشد")
    return top / bottom


def evaluate_fraction_chain(fractions, operators):
    """Evaluate fraction operations with normal arithmetic precedence."""
    if not fractions:
        raise ValueError("حداقل یک کسر وارد کن")
    if len(operators) != len(fractions) - 1:
        raise ValueError("عملگرها کامل نیستند")

    # First resolve multiplication and division, left to right.
    values = [fractions[0]]
    low_ops = []
    for symbol, value in zip(operators, fractions[1:]):
        if symbol == "×":
            values[-1] *= value
        elif symbol == "÷":
            try:
                values[-1] /= value
            except ZeroDivisionError as exc:
                raise ValueError("تقسیم بر صفر مجاز نیست") from exc
        elif symbol in ("+", "−"):
            low_ops.append(symbol)
            values.append(value)
        else:
            raise ValueError("عملگر ناشناخته است")

    result = values[0]
    for symbol, value in zip(low_ops, values[1:]):
        result = result + value if symbol == "+" else result - value
    return result


def decimal_text(value: Fraction, places=12) -> str:
    """Convert a rational to a rounded decimal without float overflow."""
    sign = "-" if value < 0 else ""
    numerator = abs(value.numerator)
    denominator = value.denominator
    whole, remainder = divmod(numerator, denominator)
    digits = []
    for _ in range(places + 1):
        remainder *= 10
        digit, remainder = divmod(remainder, denominator)
        digits.append(digit)
    # Round half up at the requested decimal place.
    if digits and digits[-1] >= 5:
        carry = 1
        for index in range(places - 1, -1, -1):
            new_digit = digits[index] + carry
            digits[index] = new_digit % 10
            carry = new_digit // 10
        whole += carry
    fractional = "".join(str(digit) for digit in digits[:places]).rstrip("0")
    return sign + str(whole) + (("." + fractional) if fractional else "")
