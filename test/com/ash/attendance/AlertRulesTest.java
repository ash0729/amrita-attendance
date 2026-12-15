package com.ash.attendance;

final class AlertRulesTest {
    public static void main(String[] args) {
        assert AlertRules.risk(0,0,75) == 0;
        assert AlertRules.risk(3,4,75) == 4;
        assert AlertRules.risk(3,5,75) == 3;
        assert AlertRules.risk(6,7,75) == 0;
        assert AlertRules.risk(6,7,90) == 3;
        assert !AlertRules.due(0, 1);
        assert !AlertRules.due(100, 100);
        assert AlertRules.due(86_400_100, 100);
        assert !AlertRules.due(86_400_101, 100);
        System.out.println("9 alert checks passed");
    }
}
