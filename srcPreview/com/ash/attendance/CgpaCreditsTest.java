package com.ash.attendance;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

/** Credits saved from AUMS Registration after an estimate was made fill only what is still empty. Synthetic data. */
@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk = 34)
public class CgpaCreditsTest {
    private static JSONObject course(String code, String grade, String credits) throws Exception {
        JSONObject c = new JSONObject().put("code", code).put("name", "Synthetic " + code);
        if (grade != null) c.put("grade", grade);
        if (credits != null) c.put("credits", credits);
        return c;
    }

    private static JSONObject root(boolean withRegistration) throws Exception {
        JSONObject grades = new JSONObject().put("sgpa", "8.50")
                .put("courses", new JSONArray().put(course("21ABC101", "A", null)).put(course("21ABC102", "B+", null)));
        JSONObject sem = new JSONObject().put("label", "1").put("grades", grades);
        if (withRegistration) sem.put("registration", new JSONObject().put("totalCredits", "7")
                .put("courses", new JSONArray().put(course("21ABC101", null, "4")).put(course("21ABC102", null, "3"))));
        JSONObject sem2 = new JSONObject().put("label", "2").put("grades", new JSONObject().put("sgpa", "9.00")
                .put("courses", new JSONArray().put(course("21ABC201", "O", null))));
        return new JSONObject().put("sems", new JSONObject().put("7", sem).put("8", sem2));
    }

    @Test public void fillsCreditsThatArrivedLater() throws Exception {
        CgpaPlan plan = CgpaPlan.fromAums(root(false), false);
        assertEquals(2, plan.missingCredits());
        CgpaCalculator.Term t = plan.terms.get(0);
        assertEquals("", t.registered);
        assertEquals("0", plan.total().counted());

        assertTrue(plan.fillCredits(root(true)));
        assertEquals("7", t.registered);
        assertEquals("7", t.credits);
        assertEquals(1, plan.missingCredits());
        for (CgpaCalculator.Course r : t.rows) assertFalse(r.credits.isEmpty());
        assertFalse("second fill changes nothing", plan.fillCredits(root(true)));
    }

    @Test public void neverReplacesTypedCredits() throws Exception {
        CgpaPlan plan = CgpaPlan.fromAums(root(false), false);
        CgpaCalculator.Term t = plan.terms.get(0);
        t.credits = "6";
        t.rows.get(0).credits = "5";
        CgpaPlan saved = CgpaPlan.read(plan.save());
        assertTrue(saved.fillCredits(root(true)));
        CgpaCalculator.Term s = saved.terms.get(0);
        assertEquals("7", s.registered);
        assertEquals("typed term credits kept", "6", s.credits);
        assertEquals("typed course credits kept", "5", s.rows.get(0).credits);
        assertEquals("3", s.rows.get(1).credits);
    }
}
