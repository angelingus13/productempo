package com.memora.app;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class FocusRulesTest {
    JSONObject timer()throws Exception{return new JSONObject().put("running",true).put("phase","work").put("end",10000).put("elapsedEnd",5000).put("clockBoot",3);}
    @Test public void monotonicClockWinsDuringSameBoot()throws Exception{assertTrue(FocusRules.active(timer(),999999,4999,3));assertFalse(FocusRules.active(timer(),0,5000,3));}
    @Test public void pauseBreakAndExpiredSessionNeverBlock()throws Exception{assertFalse(FocusRules.active(timer().put("running",false),0,1,3));assertFalse(FocusRules.active(timer().put("phase","break"),0,1,3));assertFalse(FocusRules.active(timer(),10000,1,4));}
    @Test public void domainMatchingRespectsHostBoundaries(){Set<String> set=Collections.singleton("youtube.com");assertTrue(FocusRules.blockedDomain("https://m.youtube.com/watch?v=1",set));assertTrue(FocusRules.blockedDomain("YOUTUBE.COM.",set));assertFalse(FocusRules.blockedDomain("notyoutube.com",set));assertFalse(FocusRules.blockedDomain("youtube.com.evil.example",set));assertFalse(FocusRules.blockedDomain("https://example.org/youtube.com",set));}
    @Test public void invalidAddressesAndSearchTextAreIgnored(){for(String value:new String[]{"buscar youtube.com","javascript:alert(1)","https://youtube.com@evil.com","file:///youtube.com","https://a..com","","localhost"})assertEquals(value,"",FocusRules.domain(value));}
    @Test public void domainsNormalizeUnicodeAndPorts(){assertEquals("xn--maana-pta.es",FocusRules.domain("https://mañana.es/camino"));assertEquals("example.com",FocusRules.domain("https://EXAMPLE.com:8443/a"));}
    @Test public void shieldStartsDisabledAndLeavesEssentialAppsAvailable(){android.content.Context c=RuntimeEnvironment.getApplication();c.getSharedPreferences("focus_shield",0).edit().clear().commit();assertFalse(FocusShield.prefs(c).getBoolean("enabled",false));assertFalse(FocusShield.prefs(c).getBoolean("consent",false));Set<String> essential=FocusShield.protectedPackages(c);assertTrue(essential.contains(c.getPackageName()));assertTrue(essential.contains("com.android.settings"));assertTrue(essential.contains("com.android.systemui"));}
}
