package sk.devo.app.sonosnoc;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.regex.*;

/** Minimal local UPnP client for Sonos (port 1400). Plain Java, no Android classes. */
final class Sonos {
    static int port = 1400;
    private static final int TIMEOUT = 2500;
    private static final String RC = "urn:schemas-upnp-org:service:RenderingControl:1";

    static final class Device {
        String ip, id, room, model, version;
        Boolean night; // null = speaker has no night mode
    }

    /** SSDP search; returns IP addresses of all players that answered. */
    static Set<String> discover(int millis) throws IOException {
        Set<String> ips = new LinkedHashSet<>();
        byte[] q = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
                + "MX: 1\r\nST: urn:schemas-upnp-org:device:ZonePlayer:1\r\n\r\n").getBytes("UTF-8");
        try (DatagramSocket s = new DatagramSocket()) {
            s.setBroadcast(true);
            int sent = 0;
            for (String target : new String[]{"239.255.255.250", "255.255.255.255"}) {
                try {
                    s.send(new DatagramPacket(q, q.length, InetAddress.getByName(target), 1900));
                    sent++;
                } catch (IOException ignored) { }
            }
            if (sent == 0) throw new IOException("net");
            long end = System.currentTimeMillis() + millis;
            byte[] buf = new byte[2048];
            long left;
            while ((left = end - System.currentTimeMillis()) > 0) {
                s.setSoTimeout((int) left);
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                try {
                    s.receive(p);
                } catch (SocketTimeoutException e) {
                    break;
                }
                String r = new String(buf, 0, p.getLength(), "UTF-8");
                if (r.contains("Sonos") || r.contains("ZonePlayer"))
                    ips.add(p.getAddress().getHostAddress());
            }
        }
        return ips;
    }

    static Device describe(String ip) throws IOException {
        String x = http(ip, "/xml/device_description.xml", null, null);
        Device d = new Device();
        d.ip = ip;
        d.id = tag(x, "UDN");
        d.room = tag(x, "roomName");
        d.model = tag(x, "modelName");
        d.version = tag(x, "displayVersion");
        if (d.id.isEmpty()) throw new IOException("not_sonos");
        try {
            d.night = getNight(ip);
        } catch (IOException e) {
            d.night = null;
        }
        return d;
    }

    static boolean getNight(String ip) throws IOException {
        String x = soap(ip, "GetEQ", "");
        String v = tag(x, "CurrentValue");
        if (v.isEmpty()) throw new IOException("reply");
        return v.equals("1");
    }

    static void setNight(String ip, boolean on) throws IOException {
        soap(ip, "SetEQ", "<DesiredValue>" + (on ? 1 : 0) + "</DesiredValue>");
    }

    private static String soap(String ip, String action, String extra) throws IOException {
        String body = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                + "<u:" + action + " xmlns:u=\"" + RC + "\"><InstanceID>0</InstanceID>"
                + "<EQType>NightMode</EQType>" + extra + "</u:" + action + "></s:Body></s:Envelope>";
        return http(ip, "/MediaRenderer/RenderingControl/Control", "\"" + RC + "#" + action + "\"", body);
    }

    private static String http(String ip, String path, String soapAction, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL("http", ip, port, path).openConnection(Proxy.NO_PROXY);
        c.setConnectTimeout(TIMEOUT);
        c.setReadTimeout(TIMEOUT);
        try {
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
                c.setRequestProperty("SOAPACTION", soapAction);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body.getBytes("UTF-8"));
                }
            }
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("http:" + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }

    private static String tag(String xml, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<]*)</" + name + ">").matcher(xml);
        if (!m.find()) return "";
        return m.group(1).replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&").trim();
    }
}
