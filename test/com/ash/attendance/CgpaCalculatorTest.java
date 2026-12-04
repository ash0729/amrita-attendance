package com.ash.attendance;

final class CgpaCalculatorTest {
    private static void eq(String expected, Object actual) {
        if (!expected.equals(actual.toString())) throw new AssertionError(expected + " != " + actual);
    }

    private static void rejection(Runnable action) {
        try { action.run(); } catch (IllegalArgumentException e) { return; }
        throw new AssertionError("Invalid input accepted");
    }

    public static void main(String[] args) {
        String[][] grades = {{"O","10"},{" a+ ","9.5"},{"A","9"},{"B+","8"},{"B","7"},{"C","6"},{"P","5"},{"F","0"},{"FA","0"},{"I","0"},{"8.75","8.75"},{"8,25","8.25"}};
        for (String[] grade : grades) eq(grade[1], CgpaCalculator.points(grade[0]));
        rejection(() -> CgpaCalculator.points("W"));
        rejection(() -> CgpaCalculator.points("10.01"));
        rejection(() -> CgpaCalculator.points("NaN"));
        rejection(() -> CgpaCalculator.points("1e1"));
        rejection(() -> CgpaCalculator.credits("0"));
        rejection(() -> CgpaCalculator.credits("-2"));
        eq("—", new CgpaCalculator.Totals().average());
        CgpaCalculator.Totals first = new CgpaCalculator.Totals();
        first.add(CgpaCalculator.gpa("8.5"), CgpaCalculator.credits("20"));
        CgpaCalculator.Totals second = new CgpaCalculator.Totals();
        second.add(CgpaCalculator.gpa("9"), CgpaCalculator.credits("22"));
        CgpaCalculator.Totals third = new CgpaCalculator.Totals();
        third.add(CgpaCalculator.points("A+"), CgpaCalculator.credits("4"));
        third.add(CgpaCalculator.points("P"), CgpaCalculator.credits("1"));
        third.add(CgpaCalculator.points("F"), CgpaCalculator.credits("2"));
        eq("6.14", third.average());
        first.combine(second);
        first.combine(third);
        eq("8.39", first.average());
        System.out.println("21 CGPA checks passed");
    }
}
