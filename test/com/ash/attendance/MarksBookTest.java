package com.ash.attendance;

public final class MarksBookTest {
    static int checks;

    static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception {
        MarksBook.Component quiz = new MarksBook.Component("CA 1", 7.5, 10);
        quiz.obtained = 7.0;
        check(Math.abs(quiz.percent() - 70) < 0.001, "7/10 is 70%");
        check(Math.abs(quiz.converted() - 5.25) < 0.001, "7/10 of a 7.5 quiz converts to 5.25");

        MarksBook.Component full = new MarksBook.Component("CA 1", 7.5, 7.5);
        full.obtained = 7.5;
        check(Math.abs(full.converted() - 7.5) < 0.001, "full marks keep the official weight");

        check(MarksBook.labCourse("24CYS282", "System Security Lab"), "lab name");
        check(MarksBook.labCourse("24CYS284", "Android Application Development"), "lab code pattern");
        check(!MarksBook.labCourse("24CYS213", "System Security"), "theory course");

        var theory = MarksBook.defaults(false);
        check(Math.abs(MarksBook.internalWeight(theory) - 60) < 0.001, "theory internal is 60");
        var lab = MarksBook.defaults(true);
        check(Math.abs(MarksBook.internalWeight(lab) - 60) < 0.001, "lab internal is 60");
        check(lab.get(0).weight == 20 && lab.get(1).weight == 20, "lab CA and mid-term weights");

        theory.get(0).obtained = 7.5;
        theory.get(0).max = 7.5;
        theory.get(2).obtained = 24.0;
        theory.get(2).max = 30.0;
        check(Math.abs(MarksBook.earned(theory, true) - 31.5) < 0.001, "internal total uses converted weights");
        check(Math.abs(MarksBook.enteredWeight(theory, true) - 37.5) < 0.001, "entered internal weight");

        var round = MarksBook.fromJson(MarksBook.toJson("theory", theory), false);
        check(round.get(0).obtained != null && Math.abs(round.get(0).obtained - 7.5) < 0.001, "marks survive save");
        System.out.println(checks + " marks book checks passed");
    }
}
