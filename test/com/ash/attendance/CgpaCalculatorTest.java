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
        eq("12", CgpaCalculator.semesterNumber("Semester 12"));
        eq("4", CgpaCalculator.semesterNumber("Sem. 04"));
        eq("0", CgpaCalculator.semesterNumber("Vacation"));
        CgpaCalculator.Term term = new CgpaCalculator.Term();
        term.sgpa = "8.40";
        term.registered = term.credits = "4";
        CgpaCalculator.Course theory = new CgpaCalculator.Course();
        theory.grade = "A+";
        theory.credits = "3";
        term.rows.add(theory);
        term.chooseMode(false);
        eq("false", term.courses);
        eq("8.40", term.total(false).average());
        CgpaCalculator.Course lab = new CgpaCalculator.Course();
        lab.grade = "F";
        lab.credits = "1";
        term.rows.add(lab);
        term.chooseMode(false);
        eq("true", term.courses);
        eq("7.13", term.total(false).average());
        eq("4", term.total(false).counted());
        eq("—", term.total(true).average());
        lab.grade = "W";
        eq("9.50", term.total(false).average());
        eq("1", term.total(false).remaining());
        eq("true", term.total(false).partial());
        theory.credits = "";
        eq("—", term.total(false).average());
        CgpaCalculator.Totals base = new CgpaCalculator.Totals();
        base.include("8", "20", true);
        eq("9.00", base.required("8.5", "20"));
        eq("11.00", base.required("9", "10"));
        eq("8.67", base.maximum("10"));
        eq("0.00", base.required("2", "10"));
        eq("8.77", base.required("8.1", "3"));
        rejection(() -> base.required("8", "0"));
        rejection(() -> base.required("10.1", "3"));
        base.include("0", "2.5", true);
        eq("7.11", base.average());
        eq("22.5", base.counted());
        System.out.println("CGPA weighting, imports, partial results and target checks passed");
    }
}
