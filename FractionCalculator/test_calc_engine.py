import unittest
from fractions import Fraction
from calc_engine import (
    evaluate_numeric_expression, evaluate_fraction,
    evaluate_fraction_chain, decimal_text,
)


class CalculatorTests(unittest.TestCase):
    def test_fraction_division(self):
        self.assertEqual(
            evaluate_fraction_chain(
                [Fraction(1, 3), Fraction(4, 5)], ["÷"]
            ),
            Fraction(5, 12),
        )

    def test_fraction_decimal_conversion(self):
        self.assertEqual(decimal_text(Fraction(3, 2)), "1.5")

    def test_numerator_and_denominator_expressions(self):
        self.assertEqual(
            evaluate_fraction("(2 + 3) * 4", "(8 - 2) / 3"),
            Fraction(10, 1),
        )

    def test_operator_precedence(self):
        self.assertEqual(
            evaluate_fraction_chain(
                [Fraction(1), Fraction(2), Fraction(3)], ["+", "×"]
            ),
            Fraction(7),
        )

    def test_negative_fraction(self):
        self.assertEqual(evaluate_fraction("-3", "2"), Fraction(-3, 2))

    def test_zero_denominator_rejected(self):
        with self.assertRaises(ValueError):
            evaluate_fraction("1", "0")

    def test_parentheses_and_power(self):
        self.assertEqual(evaluate_numeric_expression("(2 + 3) ** 2"), Fraction(25))


if __name__ == "__main__":
    unittest.main()
