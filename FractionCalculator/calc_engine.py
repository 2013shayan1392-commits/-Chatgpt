"""Exact rational arithmetic engine for the Fraction Calculator prototype."""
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
    """Evaluate a small arithmetic expression exactly; never use eval()."""
    expression = expression.strip()
    if not expression:
        raise ValueError("عبارت خالی است")

    try:
        tree = ast.parse(expression, mode="eval")
    except SyntaxError as exc:
        raise ValueError("عبارت ریاضی معتبر نیست") from exc

    def visit(node):
        if isinstance(node, ast.Expression):
            return visit(node.body)
        if isinstance(node, ast.Constant) and isinstance(node.value, (int, float)):
            # Preserve decimal input exactly (e.g. 0.1 -> 1/10).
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
            if not isinstance(result, Fraction):
                result = Fraction(result)
            return result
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
    """Evaluate a left-to-right chain of Fraction values."""
    if not fractions:
        raise ValueError("حداقل یک کسر وارد کن")
    if len(operators) != len(fractions) - 1:
        raise ValueError("عملگرها کامل نیستند")

    result = fractions[0]
    for symbol, value in zip(operators, fractions[1:]):
        try:
            if symbol == "+":
                result += value
            elif symbol == "−":
                result -= value
            elif symbol == "×":
                result *= value
            elif symbol == "÷":
                result /= value
            else:
                raise ValueError("عملگر ناشناخته است")
        except ZeroDivisionError as exc:
            raise ValueError("تقسیم بر صفر مجاز نیست") from exc
    return result


def decimal_text(value: Fraction, places=12) -> str:
    result = f"{float(value):.{places}f}".rstrip("0").rstrip(".")
    return result if result and result != "-0" else "0"
