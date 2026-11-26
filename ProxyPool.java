package com.orbit.chromevpn;

import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;
import org.json.*;

final class ProxyPool {
    static final String FEED = "https://cdn.jsdelivr.net/gh/proxyscrape/free-proxy-list@main/proxies/all/data.json";
    record Endpoint(String host, int port) {
        @Override public String toString() { return host + ":" + port; }
        Proxy proxy() { return new Proxy(Proxy.Type.SOCKS, new InetSocketAddress(host,port)); }
    }
    static boolean ipv4(String host) {
        if (host == null || !host.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}")) return false;
        for (String part : host.split("\\.")) if (Integer.parseInt(part)>255) return false;
        return true;
    }
    static boolean publicV4(String h) {
        if (!ipv4(h)) return false;
        String[] s=h.split("\\."); int a=Integer.parseInt(s[0]), b=Integer.parseInt(s[1]), c=Integer.parseInt(s[2]);
        return !(a==0||a==10||a==127||a>=224||a==169&&b==254||a==172&&b>=16&&b<=31||a==192&&(b==168||b==0)||a==100&&b>=64&&b<=127||a==198&&(b==18||b==19)||a==198&&b==51&&c==100||a==203&&b==0&&c==113);
    }
    static List<Endpoint> parse(String raw) {
        LinkedHashSet<Endpoint> out=new LinkedHashSet<>();
        for(String line:raw.split("[\\r\\n]+")) {
            String v=line.trim(); if(v.isEmpty())continue;
            if(v.startsWith("socks5://"))v=v.substring(9);
            String[] p=v.split(":",-1);
            if(p.length!=2||!ipv4(p[0]))throw new IllegalArgumentException("Use IPv4:port for each SOCKS5 endpoint");
            int port=Integer.parseInt(p[1]); if(port<1||port>65535)throw new IllegalArgumentException("Invalid port");
            out.add(new Endpoint(p[0],port));
        }
        return new ArrayList<>(out);
    }
    static String get(String url, Proxy proxy, int limit) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection(proxy);
        c.setConnectTimeout(5000); c.setReadTimeout(5000); c.setInstanceFollowRedirects(false); c.setUseCaches(false);
        try {
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] b=new byte[4096]; int n;
                while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Response too large");out.write(b,0,n);}
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally { c.disconnect(); }
    }
    static String exit(Endpoint p) throws Exception {
        String ip=new JSONObject(get("https://api.ipify.org/?format=json&t="+System.nanoTime(),p==null?Proxy.NO_PROXY:p.proxy(),4096)).getString("ip");
        if(!ipv4(ip)&&!ip.matches("[0-9a-fA-F:]+"))throw new IOException("Invalid IP response");
        if(!ipv4(ip)&&!ip.contains(":"))throw new IOException("Invalid IP response");
        return ip;
    }
    static List<Endpoint> importPublic() throws Exception {
        JSONArray rows=new JSONArray(get(FEED,Proxy.NO_PROXY,8*1024*1024));
        LinkedHashSet<Endpoint> out=new LinkedHashSet<>();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i); if(r==null||!"socks5".equals(r.optString("protocol")))continue;
            String h=r.optString("ip"); int p=r.optInt("port");
            if(publicV4(h)&&p>0&&p<=65535)out.add(new Endpoint(h,p));
        }
        return new ArrayList<>(out);
    }
}
