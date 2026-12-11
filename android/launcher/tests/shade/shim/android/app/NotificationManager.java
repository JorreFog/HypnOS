package android.app;

import fake.Fake;

/** the system's side: notification access, and the automatic zen rules (Fake.rules: id to on; Fake.ruleNames) */
public class NotificationManager {
    public static final int INTERRUPTION_FILTER_PRIORITY = 2;
    public boolean isNotificationListenerAccessGranted(android.content.ComponentName c) { return Fake.access; }
    public AutomaticZenRule getAutomaticZenRule(String id) {
        return Fake.rules.containsKey(id) ? new AutomaticZenRule.Builder(Fake.ruleNames.get(id), null).build() : null;
    }
    public String addAutomaticZenRule(AutomaticZenRule r) {
        String id = "rule" + Fake.rules.size();
        Fake.rules.put(id, false);
        Fake.ruleNames.put(id, r.name);
        Fake.log.add("add rule " + r.name);
        return id;
    }
    public void setAutomaticZenRuleState(String id, android.service.notification.Condition c) {
        if (!Fake.rules.containsKey(id)) throw new SecurityException("not this app's rule");
        boolean on = c.state == android.service.notification.Condition.STATE_TRUE;
        Fake.rules.put(id, on);
        Fake.log.add("rule " + Fake.ruleNames.get(id) + (on ? " on" : " off"));
    }
}
