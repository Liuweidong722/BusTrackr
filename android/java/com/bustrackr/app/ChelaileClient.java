package com.bustrackr.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** 车来了公开协议客户端：MD5 签名 + AES-256-ECB 解密信封。 */
public final class ChelaileClient {

    private static final String BASE_DOMAIN = "https://web.chelaile.net.cn";
    private static final String BASE_URL = BASE_DOMAIN + "/api";
    private static final String SIGN_SALT = "qwihrnbtmj";
    private static final String AES_KEY = "FF32AE65FBFD19414EAAFF6291A54B42";

    private static final String[][] DEFAULT_PARAM_ARRAY = {
            {"s", "h5"}, {"wxs", "wx_app"}, {"sign", "1"}, {"h5RealData", "1"},
            {"v", "3.11.28"}, {"src", "weixinapp_cx"}, {"ctm_mp", "mp_wx"}, {"vc", "2"},
            {"favoriteGray", "1"}, {"gpstype", "wgs"}, {"geo_type", "wgs"}, {"scene", "1256"},
    };

    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/132.0.0.0 Safari/537.36 MicroMessenger/7.0.20.1781(0x6700143B) "
                    + "NetType/WIFI MiniProgramEnv/Windows WindowsWechat/WMPF WindowsWechat(0x63090a13) "
                    + "UnifiedPCWindowsWechat(0xf254160a) XWEB/18055";

    private ChelaileClient() {
    }

    private static Map<String, String> defaults() {
        Map<String, String> m = new LinkedHashMap<>();
        for (String[] kv : DEFAULT_PARAM_ARRAY) m.put(kv[0], kv[1]);
        return m;
    }

    private static String md5Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("md5 failed", e);
        }
    }

    static String sign(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (!first) sb.append('&');
            first = false;
            sb.append('"').append(e.getKey()).append("\"=\"").append(e.getValue()).append('"');
        }
        sb.append(SIGN_SALT);
        return md5Hex(sb.toString());
    }

    static String decrypt(String ciphertext) {
        try {
            byte[] keyBytes = AES_KEY.getBytes(StandardCharsets.UTF_8);
            Cipher c = Cipher.getInstance("AES/ECB/PKCS5Padding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(keyBytes, "AES"));
            byte[] plain = c.doFinal(Base64Decode(ciphertext));
            return new String(plain, StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("decrypt failed: " + e.getMessage(), e);
        }
    }

    private static byte[] Base64Decode(String s) {
        return java.util.Base64.getDecoder().decode(s.replaceAll("\\s", ""));
    }

    private static String encode(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (!first) sb.append('&');
            first = false;
            try {
                sb.append(URLEncoder.encode(e.getKey(), "UTF-8"))
                        .append('=')
                        .append(URLEncoder.encode(e.getValue() == null ? "" : e.getValue(), "UTF-8"));
            } catch (Exception ex) {
                throw new RuntimeException("urlencode failed", ex);
            }
        }
        return sb.toString();
    }

    private static String rawGet(String urlString) {
        try {
            URL url = new URL(urlString);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(12000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("Host", "web.chelaile.net.cn");
            conn.setRequestProperty("User-Agent", UA);
            conn.setRequestProperty("xweb_xhr", "1");
            conn.setRequestProperty("Content-Type", "text");
            conn.setRequestProperty("Accept", "*/*");
            conn.setRequestProperty("Sec-Fetch-Site", "cross-site");
            conn.setRequestProperty("Sec-Fetch-Mode", "cors");
            conn.setRequestProperty("Sec-Fetch-Dest", "empty");
            conn.setRequestProperty("Referer", "https://servicewechat.com/wx71d589ea01ce3321/814/page-frame.html");
            conn.setRequestProperty("Accept-Encoding", "gzip, deflate");
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");

            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in == null) throw new RuntimeException("empty stream, http " + code);
            String enc = conn.getContentEncoding();
            if ("gzip".equalsIgnoreCase(enc)) in = new GZIPInputStream(in);
            else if ("deflate".equalsIgnoreCase(enc)) in = new InflaterInputStream(in);
            String body = readAll(in);
            conn.disconnect();
            return body;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("request failed: " + e.getMessage(), e);
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return bos.toString("UTF-8");
    }

    /** 加密信封请求：返回 jsonr.data（必要时解密 encryptResult）。 */
    static JSONObject request(String path, Map<String, String> params) {
        Map<String, String> all = defaults();
        all.putAll(params);
        all.put("cryptoSign", sign(all));
        String body = rawGet(BASE_URL + path + "?" + encode(all));
        return parseEnvelope(body);
    }

    /** 明文接口（城市列表）。 */
    static JSONObject requestPlain(String path, Map<String, String> params) {
        Map<String, String> all = defaults();
        all.putAll(params);
        String body = rawGet(BASE_DOMAIN + path + "?" + encode(all));
        try {
            JSONObject json = new JSONObject(body);
            return json.getJSONObject("data");
        } catch (Exception e) {
            throw new RuntimeException("plain response missing data: " + e.getMessage(), e);
        }
    }

    private static JSONObject parseEnvelope(String raw) {
        try {
            int start = raw.indexOf('{');
            if (start < 0) throw new RuntimeException("not json");
            int depth = 0;
            int end = start;
            for (int i = start; i < raw.length(); i++) {
                char c = raw.charAt(i);
                if (c == '{') depth++;
                else if (c == '}') {
                    depth--;
                    if (depth == 0) {
                        end = i + 1;
                        break;
                    }
                }
            }
            JSONObject envelope = new JSONObject(raw.substring(start, end));
            JSONObject data = envelope.getJSONObject("jsonr").getJSONObject("data");
            if (data.has("encryptResult")) {
                return new JSONObject(decrypt(data.getString("encryptResult")));
            }
            return data;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("envelope parse failed: " + e.getMessage(), e);
        }
    }

    // ---------- 各端点 ----------

    public static JSONArray cityList() throws Exception {
        JSONObject data = requestPlain("/wwd/ncitylist", new LinkedHashMap<String, String>());
        JSONArray list = data.optJSONArray("cityList");
        JSONArray out = new JSONArray();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.getJSONObject(i);
            if (c.optInt("isHot", 0) != 1) continue;
            out.put(new JSONObject()
                    .put("cityId", c.optString("cityId"))
                    .put("cityName", c.optString("cityName"))
                    .put("pinyin", c.optString("pinyin"))
                    .put("supportSubway", c.optInt("supportSubway") == 1)
                    .put("hot", true));
        }
        return out;
    }

    /** 全量城市（按名称查 id 用）。 */
    public static JSONArray cityListAll() throws Exception {
        JSONObject data = requestPlain("/wwd/ncitylist", new LinkedHashMap<String, String>());
        JSONArray list = data.optJSONArray("cityList");
        JSONArray out = new JSONArray();
        if (list == null) return out;
        for (int i = 0; i < list.length(); i++) {
            JSONObject c = list.getJSONObject(i);
            out.put(new JSONObject()
                    .put("cityId", c.optString("cityId"))
                    .put("cityName", c.optString("cityName"))
                    .put("pinyin", c.optString("pinyin"))
                    .put("supportSubway", c.optInt("supportSubway") == 1)
                    .put("hot", c.optInt("isHot") == 1));
        }
        return out;
    }

    public static JSONObject search(String cityId, String key) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cityId", cityId);
        p.put("localCityId", cityId);
        p.put("key", key);
        p.put("supportPhyStn", "true");
        return request("/bus/query!nSearch.action", p);
    }

    public static JSONObject lineDetail(String cityId, String lineId, String lat, String lng) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cityId", cityId);
        p.put("localCityId", cityId);
        p.put("lineId", lineId);
        p.put("lat", lat == null ? "" : lat);
        p.put("lng", lng == null ? "" : lng);
        p.put("geo_lat", lat == null ? "" : lat);
        p.put("geo_lng", lng == null ? "" : lng);
        return request("/bus/line!encryptedLineDetail.action", p);
    }

    public static JSONObject lineRealtime(String cityId, String lineId, String targetOrder,
                                          String stationId, String lat, String lng) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cshow", "busDetail");
        p.put("specail", "0");
        p.put("specialType", "undefined");
        p.put("cityId", cityId);
        p.put("localCityId", cityId);
        p.put("lineId", lineId);
        p.put("targetOrder", targetOrder);
        p.put("specialTargetOrder", targetOrder);
        p.put("stationId", stationId == null ? "" : stationId);
        p.put("lat", lat == null ? "" : lat);
        p.put("lng", lng == null ? "" : lng);
        p.put("geo_lat", lat == null ? "" : lat);
        p.put("geo_lng", lng == null ? "" : lng);
        p.put("userId", "");
        p.put("h5Id", "");
        p.put("unionId", "");
        p.put("accountId", "");
        p.put("secret", "");
        return request("/bus/line!encryptedBusDetail.action", p);
    }

    public static JSONObject lineRoute(String cityId, String lineId) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cityId", cityId);
        p.put("localCityId", cityId);
        p.put("lineId", lineId);
        return request("/bus/line!lineRoute.action", p);
    }

    public static JSONObject stopDetail(String cityId, String physicalStId, String namesakeStId,
                                        String lat, String lng) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cityId", cityId);
        p.put("localCityId", cityId);
        p.put("physicalStId", physicalStId);
        p.put("namesakeStId", namesakeStId == null ? "" : namesakeStId);
        p.put("firstLineId", "");
        p.put("stationId", "");
        p.put("lat", lat == null ? "" : lat);
        p.put("lng", lng == null ? "" : lng);
        p.put("geo_lat", lat == null ? "" : lat);
        p.put("geo_lng", lng == null ? "" : lng);
        p.put("actionState", "1");
        p.put("permission", "0");
        return request("/bus/stop!encryptedPhyStnDetail.action", p);
    }

    public static JSONObject nearby(String cityId, String lat, String lng, String limit) {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("cityId", cityId);
        p.put("localCityId", "undefined");
        p.put("lat", lat);
        p.put("lng", lng);
        p.put("geo_lat", lat);
        p.put("geo_lng", lng);
        p.put("type", "5");
        p.put("permission", "0");
        return request("/bus/stop!encryptedHomePage.action", p);
    }

    /** 健康探测：返回热门城市列表；失败抛异常。 */
    public static JSONArray ping() throws Exception {
        return cityList();
    }
}
