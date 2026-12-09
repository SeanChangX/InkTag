package com.tnepd.utils;
import com.tnepd.driver.bean.PowerProfileData;
import java.util.ArrayList;
/** Harness stub replacing the Gson-based parser: parses the tiny fixed JSON shape {"datas":[...],"name":"..","sample_interval":x}. */
public abstract class e {
    public static Object a(String s, Class cls) {
        PowerProfileData p = new PowerProfileData();
        p.raw = s;
        int i = s.indexOf("\"datas\":[");
        p.datas = new ArrayList<>();
        if (i >= 0) {
            int j = s.indexOf(']', i);
            String body = s.substring(i + 9, j).trim();
            if (!body.isEmpty()) for (String t : body.split(",")) p.datas.add(Double.parseDouble(t.trim()));
        }
        int k = s.indexOf("\"sample_interval\":");
        if (k >= 0) {
            int end = k + 18; while (end < s.length() && "0123456789.eE+-".indexOf(s.charAt(end)) >= 0) end++;
            p.sample_interval = Double.parseDouble(s.substring(k + 18, end));
        }
        int n = s.indexOf("\"name\":\"");
        if (n >= 0) p.name = s.substring(n + 8, s.indexOf('"', n + 8));
        return p;
    }
}
