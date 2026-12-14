package com.memora.app;
import org.json.JSONObject;
import java.net.IDN;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

final class FocusRules {
    static boolean active(JSONObject timer,long wall,long elapsed,int boot) {
        if(!timer.optBoolean("running")||!timer.optString("phase").equals("work"))return false;
        if(boot>=0 && timer.optInt("clockBoot",-1)==boot && timer.has("elapsedEnd"))return timer.optLong("elapsedEnd")>elapsed;
        return timer.optLong("end")>wall;
    }
    static String domain(String text) {
        try {
            String value=text.trim();
            if(value.isEmpty()||value.length()>2048||value.matches(".*[\\s\\\\].*"))return "";
            URI uri=new URI(value.contains("://")?value:"https://"+value);
            if(!"https".equalsIgnoreCase(uri.getScheme())&&!"http".equalsIgnoreCase(uri.getScheme()))return "";
            String host=uri.getHost();
            if(host==null){String authority=uri.getRawAuthority();if(authority==null||authority.contains("@")||authority.contains(":"))return "";host=authority;}
            if(uri.getUserInfo()!=null)return "";
            host=IDN.toASCII(host,IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            while(host.endsWith("."))host=host.substring(0,host.length()-1);
            if(host.length()>253||!host.contains(".")||!host.matches("[a-z0-9.-]+")||host.contains(".."))return "";
            return host;
        }catch(Exception invalid){return "";}
    }
    static boolean blockedDomain(String address,Set<String> blocked) {
        String host=domain(address);if(host.isEmpty())return false;
        for(String rule:blocked)if(host.equals(rule)||host.endsWith("."+rule))return true;
        return false;
    }
}
