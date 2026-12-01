package com.bustrackr.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLDecoder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** /api 路由分发与响应整形，输出与 Web 版一致的 lean JSON。 */
public final class ApiBridge {

    private ApiBridge() {
    }

    // ---------- 工具 ----------

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> m = new HashMap<>();
        if (query == null || query.isEmpty()) return m;
        for (String kv : query.split("&")) {
            int i = kv.indexOf('=');
            if (i <= 0) continue;
            try {
                m.put(URLDecoder.decode(kv.substring(0, i), "UTF-8"),
                        URLDecoder.decode(kv.substring(i + 1), "UTF-8"));
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    private static double haversine(double lat1, double lng1, double lat2, double lng2) {
        if (Double.isNaN(lat1) || Double.isNaN(lng1) || Double.isNaN(lat2) || Double.isNaN(lng2))
            return Double.MAX_VALUE;
        double R = 6371000.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return R * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private static JSONObject leanBus(JSONObject b) throws Exception {
        JSONObject out = new JSONObject();
        out.put("busId", b.optString("busId", ""));
        if (b.has("licence") && b.optString("licence").length() > 0) out.put("licence", b.optString("licence"));
        out.put("order", b.optInt("order", 0));
        out.put("lat", b.optDouble("lat", Double.NaN));
        out.put("lng", b.optDouble("lng", Double.NaN));
        out.put("speed", b.optDouble("speed", 0));
        out.put("capacity", b.optInt("capacity", 0));
        if (b.has("distanceToWaitStn") && b.optDouble("distanceToWaitStn", -1) >= 0) {
            out.put("distanceToWaitStn", b.optDouble("distanceToWaitStn"));
        }
        if (b.optString("nextStationName").length() > 0) out.put("nextStop", b.optString("nextStationName"));
        JSONObject travels = null;
        JSONArray t = b.optJSONArray("travels");
        if (t != null && t.length() > 0) travels = t.optJSONObject(0);
        if (travels == null && b.has("travelTime")) travels = b;
        if (travels != null && travels.optDouble("travelTime", -1) >= 0) {
            JSONObject eta = new JSONObject();
            eta.put("travelTime", travels.optDouble("travelTime"));
            eta.put("arrivalTime", travels.has("arrivalTime") ? travels.optDouble("arrivalTime") : -1);
            if (travels.optString("recommTip").length() > 0) eta.put("displayTime", travels.optString("recommTip"));
            out.put("eta", eta);
        } else {
            out.put("eta", JSONObject.NULL);
        }
        return out;
    }

    private static JSONObject leanStation(JSONObject s) throws Exception {
        JSONObject out = new JSONObject();
        out.put("order", s.optInt("order", 0));
        out.put("sId", s.optString("sId", ""));
        out.put("sn", s.optString("sn", ""));
        out.put("wgsLat", s.optDouble("wgsLat", Double.NaN));
        out.put("wgsLng", s.optDouble("wgsLng", Double.NaN));
        if (s.optString("physicalStId").length() > 0) out.put("physicalStId", s.optString("physicalStId"));
        if (s.optString("namesakeStId").length() > 0) out.put("namesakeStId", s.optString("namesakeStId"));
        JSONArray metros = new JSONArray();
        JSONArray ms = s.optJSONArray("metros");
        if (ms != null) {
            for (int i = 0; i < ms.length(); i++) {
                JSONObject m = ms.getJSONObject(i);
                metros.put(new JSONObject()
                        .put("name", m.optString("fullName", m.optString("name", "")))
                        .put("lineNo", m.optString("lineNo", ""))
                        .put("color", m.optString("color", "")));
            }
        }
        out.put("metros", metros);
        return out;
    }

    private static JSONObject lineBrief(JSONObject li) throws Exception {
        JSONObject line = li.optJSONObject("line");
        if (line == null) return null;
        JSONObject out = new JSONObject();
        out.put("lineId", line.optString("lineId", ""));
        out.put("name", line.optString("name", ""));
        out.put("direction", line.optInt("direction", 0));
        out.put("startSn", line.optString("startSn", ""));
        out.put("endSn", line.optString("endSn", ""));
        if (line.optString("firstTime").length() > 0) out.put("firstTime", line.optString("firstTime"));
        if (line.optString("lastTime").length() > 0) out.put("lastTime", line.optString("lastTime"));
        if (line.optString("price").length() > 0) out.put("price", line.optString("price"));
        JSONObject tgt = li.optJSONObject("targetStation");
        if (tgt != null) {
            out.put("targetOrder", tgt.optInt("order", 0));
            out.put("targetStationId", tgt.optString("sId", ""));
        }
        JSONArray buses = new JSONArray();
        JSONArray st = li.optJSONArray("stnStates");
        if (st != null) {
            for (int i = 0; i < st.length(); i++) {
                JSONObject b = st.getJSONObject(i);
                JSONObject lb = new JSONObject();
                lb.put("busId", b.optString("busId", ""));
                lb.put("order", b.optInt("order", 0));
                lb.put("arrivalTime", b.has("arrivalTime") ? b.optDouble("arrivalTime") : -1);
                lb.put("travelTime", b.has("travelTime") ? b.optDouble("travelTime") : -1);
                if (b.has("distanceToDest")) lb.put("distanceToDest", b.optDouble("distanceToDest"));
                lb.put("capacity", b.optInt("capacity", 0));
                buses.put(lb);
            }
        }
        out.put("buses", buses);
        return out;
    }

    // ---------- 路由 ----------

    public static String dispatch(String path, String rawQuery) {
        Map<String, String> q = parseQuery(rawQuery);
        String cityId = opt(q, "cityId", "053");
        try {
            if (path.equals("/api/status")) {
                JSONArray cities = ChelaileClient.ping();
                return new JSONObject()
                        .put("mode", "live")
                        .put("reason", "车来了实时数据协议连通")
                        .put("cities", mergeCities(cities))
                        .put("tick", System.currentTimeMillis() / 1000)
                        .toString();
            }
            if (path.equals("/api/cities")) {
                return new JSONObject().put("cities", mergeCities(ChelaileClient.ping())).toString();
            }
            if (path.equals("/api/search")) {
                return shapeSearch(cityId, opt(q, "q", "")).toString();
            }

            String[] parts = path.split("/");
            // /api/line/{id}[/{sub}]
            if (parts.length >= 4 && parts[2].equals("line")) {
                String lineId = URLDecoder.decode(parts[3], "UTF-8");
                String sub = parts.length >= 5 ? parts[4] : "detail";
                if (sub.equals("detail")) return shapeLineDetail(cityId, lineId, q).toString();
                if (sub.equals("realtime")) return shapeRealtime(cityId, lineId, q).toString();
                if (sub.equals("route")) return shapeRoute(cityId, lineId).toString();
                if (sub.equals("timetable")) return shapeTimetable(cityId, lineId).toString();
                return err("unknown sub-resource");
            }
            if (parts.length >= 4 && parts[2].equals("stop")) {
                String physicalStId = URLDecoder.decode(parts[3], "UTF-8");
                return shapeStopDetail(cityId, physicalStId, q).toString();
            }
            if (path.equals("/api/nearby")) {
                return shapeNearby(cityId, q).toString();
            }
            return err("unknown api");
        } catch (Exception e) {
            return err("数据请求失败: " + e.getMessage());
        }
    }

    private static String opt(Map<String, String> m, String k, String def) {
        String v = m.get(k);
        return v == null || v.isEmpty() ? def : v;
    }

    private static String err(String msg) {
        try {
            return new JSONObject().put("error", msg).toString();
        } catch (Exception e) {
            return "{\"error\":\"" + msg.replace("\"", "'") + "\"}";
        }
    }

    private static JSONArray mergeCities(JSONArray hot) throws Exception {
        // 置顶石家庄（不在热门列表时）
        Set<String> seen = new HashSet<>();
        JSONArray merged = new JSONArray();
        for (int i = 0; i < hot.length(); i++) {
            JSONObject c = hot.getJSONObject(i);
            seen.add(c.optString("cityId"));
            merged.put(c);
        }
        if (!seen.contains("053")) {
            merged.put(new JSONObject()
                    .put("cityId", "053").put("cityName", "石家庄").put("pinyin", "ShiJiaZhuang")
                    .put("supportSubway", true).put("hot", true));
        }
        return merged;
    }

    // ---------- 整形 ----------

    private static JSONObject shapeSearch(String cityId, String key) throws Exception {
        JSONObject raw = ChelaileClient.search(cityId, key);
        JSONObject result = raw.optJSONObject("result");
        if (result == null) result = new JSONObject();
        JSONArray rawLines = result.optJSONArray("lines");
        JSONArray lines = new JSONArray();
        Map<String, JSONObject> groups = new HashMap<>();
        if (rawLines != null) {
            for (int i = 0; i < rawLines.length(); i++) {
                JSONObject l = rawLines.getJSONObject(i);
                String groupKey = l.optString("lineNo").length() > 0
                        ? l.optString("lineNo")
                        : l.optString("name") + "::" + l.optString("lineId");
                JSONObject g = groups.get(groupKey);
                if (g == null) {
                    g = new JSONObject()
                            .put("name", l.optString("name", ""))
                            .put("lineNo", l.optString("lineNo", ""))
                            .put("isSubway", l.optInt("subwayV2") == 1)
                            .put("directions", new JSONArray())
                            .put("lineId", "")
                            .put("direction", 0)
                            .put("startSn", "")
                            .put("endSn", "");
                    groups.put(groupKey, g);
                    lines.put(g);
                }
                JSONObject dir = new JSONObject()
                        .put("direction", l.optInt("direction", 0))
                        .put("lineId", l.optString("lineId", ""))
                        .put("startSn", l.optString("startSn", ""))
                        .put("endSn", l.optString("endSn", ""));
                g.getJSONArray("directions").put(dir);
                if (l.optInt("direction", 0) == 0 || g.optString("lineId").isEmpty()) {
                    g.put("lineId", l.optString("lineId", ""));
                    g.put("direction", l.optInt("direction", 0));
                    g.put("startSn", l.optString("startSn", ""));
                    g.put("endSn", l.optString("endSn", ""));
                }
            }
        }
        JSONArray stations = new JSONArray();
        JSONArray rawStations = result.optJSONArray("stations");
        if (rawStations != null) {
            for (int i = 0; i < rawStations.length(); i++) {
                JSONObject s = rawStations.getJSONObject(i);
                JSONObject o = new JSONObject()
                        .put("sId", s.optString("sId", ""))
                        .put("sn", s.optString("sn", ""))
                        .put("lat", s.optDouble("lat", Double.NaN))
                        .put("lng", s.optDouble("lng", Double.NaN))
                        .put("gpsType", s.optString("gpsType", "wgs").equals("gcj") ? "gcj" : "wgs")
                        .put("isSubway", s.optInt("subwayV2") == 1);
                if (s.optString("physicalStId").length() > 0) o.put("physicalStId", s.optString("physicalStId"));
                if (s.optString("namesakeStId").length() > 0) o.put("namesakeStId", s.optString("namesakeStId"));
                stations.put(o);
            }
        }
        JSONArray pois = new JSONArray();
        JSONArray rawPois = result.optJSONArray("pois");
        if (rawPois != null) {
            for (int i = 0; i < rawPois.length(); i++) {
                JSONObject p = rawPois.getJSONObject(i);
                pois.put(new JSONObject()
                        .put("name", p.optString("sn1", ""))
                        .put("address", p.optString("sn1Address", ""))
                        .put("tag", p.optString("sn1Tag", ""))
                        .put("district", p.optString("adname", ""))
                        .put("lat", p.optDouble("lat", Double.NaN))
                        .put("lng", p.optDouble("lng", Double.NaN))
                        .put("gpsType", "gcj"));
            }
        }
        return new JSONObject()
                .put("highlightKey", raw.optString("highlightKey", ""))
                .put("lines", lines)
                .put("stations", stations)
                .put("pois", pois)
                .put("suggested", new JSONArray())
                .put("source", "live");
    }

    private static JSONObject shapeLineDetail(String cityId, String lineId, Map<String, String> q) throws Exception {
        JSONObject raw = ChelaileClient.lineDetail(cityId, lineId,
                opt(q, "lat", ""), opt(q, "lng", ""));
        JSONObject lf = raw.optJSONObject("line");
        if (lf == null) lf = new JSONObject();
        JSONObject line = new JSONObject()
                .put("lineId", lf.optString("lineId", ""))
                .put("name", lf.optString("name", ""))
                .put("lineNo", lf.optString("lineNo", ""))
                .put("direction", lf.optInt("direction", 0))
                .put("startSn", lf.optString("startSn", ""))
                .put("endSn", lf.optString("endSn", ""))
                .put("firstTime", lf.optString("firstTime", ""))
                .put("lastTime", lf.optString("lastTime", ""))
                .put("price", lf.optString("price", ""))
                .put("stationsNum", lf.optInt("stationsNum", 0));
        JSONArray stations = new JSONArray();
        JSONArray ss = raw.optJSONArray("stations");
        if (ss != null) for (int i = 0; i < ss.length(); i++) stations.put(leanStation(ss.getJSONObject(i)));
        JSONArray buses = new JSONArray();
        JSONArray bb = raw.optJSONArray("buses");
        if (bb != null) for (int i = 0; i < bb.length(); i++) buses.put(leanBus(bb.getJSONObject(i)));

        JSONObject out = new JSONObject()
                .put("line", line)
                .put("stations", stations)
                .put("buses", buses)
                .put("targetOrder", raw.optInt("targetOrder", 0))
                .put("source", "live");
        JSONArray others = raw.optJSONArray("otherlines");
        if (others != null && others.length() > 0) {
            JSONObject rev = others.getJSONObject(0);
            JSONObject r = new JSONObject()
                    .put("lineId", rev.optString("lineId", ""))
                    .put("startSn", rev.optString("startSn", ""))
                    .put("endSn", rev.optString("endSn", ""))
                    .put("firstTime", rev.optString("firstTime", ""))
                    .put("lastTime", rev.optString("lastTime", ""))
                    .put("price", rev.optString("price", ""));
            out.put("reverseDirection", r);
        } else {
            out.put("reverseDirection", JSONObject.NULL);
        }
        if (raw.optString("depDesc").length() > 0) out.put("depDesc", raw.optString("depDesc"));
        if (raw.optString("preArrivalTime").length() > 0) out.put("preArrivalTime", raw.optString("preArrivalTime"));
        if (line.optString("lineId").isEmpty() && stations.length() == 0 && buses.length() == 0) {
            out.put("empty", true);
            out.put("hint", "上游无数据（可能是地铁线路或已停运线路）");
        }
        return out;
    }

    private static JSONObject shapeRealtime(String cityId, String lineId, Map<String, String> q) throws Exception {
        String targetOrder = opt(q, "targetOrder", "1");
        JSONObject raw = ChelaileClient.lineRealtime(cityId, lineId, targetOrder,
                opt(q, "stationId", ""), opt(q, "lat", ""), opt(q, "lng", ""));
        JSONObject lf = raw.optJSONObject("line");
        if (lf == null) lf = new JSONObject();
        JSONArray buses = new JSONArray();
        JSONArray bb = raw.optJSONArray("buses");
        if (bb != null) for (int i = 0; i < bb.length(); i++) buses.put(leanBus(bb.getJSONObject(i)));
        return new JSONObject()
                .put("line", new JSONObject()
                        .put("lineId", lf.optString("lineId", ""))
                        .put("name", lf.optString("name", ""))
                        .put("direction", lf.optInt("direction", 0))
                        .put("endSn", lf.optString("endSn", "")))
                .put("targetOrder", raw.optInt("targetOrder", Integer.parseInt(targetOrder)))
                .put("realData", raw.optBoolean("realData", false))
                .put("buses", buses)
                .put("note", "上游仅对最近一辆车给出到站预测，其余车辆仅含位置信息。")
                .put("source", "live");
    }

    private static JSONObject shapeRoute(String cityId, String lineId) throws Exception {
        JSONObject raw = ChelaileClient.lineRoute(cityId, lineId);
        JSONArray route = raw.optJSONArray("route");
        JSONArray points = new JSONArray();
        int stopCount = 0;
        if (route != null) {
            for (int i = 0; i < route.length(); i++) {
                JSONObject p = route.getJSONObject(i);
                JSONObject o = new JSONObject().put("lat", p.optDouble("lat")).put("lng", p.optDouble("lng"));
                if (p.has("stopOrder")) {
                    o.put("stopOrder", p.getInt("stopOrder"));
                    stopCount++;
                }
                points.put(o);
            }
        }
        return new JSONObject()
                .put("pointCount", points.length())
                .put("stopCount", stopCount)
                .put("points", points)
                .put("source", "live");
    }

    private static JSONObject shapeTimetable(String cityId, String lineId) throws Exception {
        return new JSONObject()
                .put("line", new JSONObject().put("lineId", lineId))
                .put("timeTableType", 2)
                .put("mode", "interval")
                .put("timetable", JSONObject.NULL)
                .put("note", "固定间隔发车，上游不提供逐班时刻。")
                .put("source", "live");
    }

    private static JSONObject shapeStopDetail(String cityId, String physicalStId, Map<String, String> q) throws Exception {
        JSONObject raw = ChelaileClient.stopDetail(cityId, physicalStId,
                opt(q, "namesakeStId", ""), opt(q, "lat", ""), opt(q, "lng", ""));
        JSONArray stationList = raw.optJSONArray("stationList");
        JSONArray stations = new JSONArray();
        if (stationList != null) {
            for (int i = 0; i < stationList.length(); i++) {
                JSONObject st = stationList.getJSONObject(i);
                JSONObject o = new JSONObject()
                        .put("sId", st.optString("sId", ""))
                        .put("sn", st.optString("sn", ""))
                        .put("lat", st.optDouble("lat", Double.NaN))
                        .put("lng", st.optDouble("lng", Double.NaN));
                if (st.has("distance")) o.put("distance", st.optDouble("distance"));
                JSONArray lines = new JSONArray();
                JSONArray ls = st.optJSONArray("lines");
                if (ls != null) {
                    for (int j = 0; j < ls.length(); j++) {
                        JSONObject lb = lineBrief(ls.getJSONObject(j));
                        if (lb != null && (lb.optString("lineId").length() > 0
                                || lb.optString("startSn").length() > 0)) lines.put(lb);
                    }
                }
                o.put("lines", lines);
                JSONArray metros = new JSONArray();
                JSONArray ms = st.optJSONArray("metros");
                if (ms != null) {
                    for (int j = 0; j < ms.length(); j++) {
                        JSONObject m = ms.getJSONObject(j);
                        metros.put(new JSONObject()
                                .put("name", m.optString("fullName", ""))
                                .put("lineNo", m.optString("lineNo", ""))
                                .put("color", m.optString("color", "")));
                    }
                }
                o.put("metros", metros);
                stations.put(o);
            }
        }
        stations = enrichPlatforms(stations, cityId);
        return new JSONObject().put("stations", stations).put("source", "live");
    }

    /** 站台线路稀疏时，用附近站点数据按坐标就近合并（<160m）。 */
    private static JSONArray enrichPlatforms(JSONArray stations, String cityId) throws Exception {
        int lineCount = 0;
        for (int i = 0; i < stations.length(); i++) {
            lineCount += stations.getJSONObject(i).getJSONArray("lines").length();
        }
        if (stations.length() == 0 || lineCount >= 3) return stations;
        JSONObject base = stations.getJSONObject(0);
        if (!base.has("lat")) return stations;

        JSONObject near;
        try {
            Map<String, String> pq = new HashMap<>();
            pq.put("lat", String.valueOf(base.getDouble("lat")));
            pq.put("lng", String.valueOf(base.getDouble("lng")));
            pq.put("limit", "12");
            near = shapeNearby(cityId, pq);
        } catch (Exception e) {
            return stations;
        }
        JSONArray nearStops = near.optJSONArray("stops");
        if (nearStops == null) return stations;

        Set<String> seen = new HashSet<>();
        for (int i = 0; i < stations.length(); i++) {
            JSONArray lines = stations.getJSONObject(i).getJSONArray("lines");
            for (int j = 0; j < lines.length(); j++) {
                JSONObject l = lines.getJSONObject(j);
                seen.add(l.optString("lineId").length() > 0 ? l.optString("lineId") : l.optString("name"));
            }
        }
        for (int i = 0; i < nearStops.length(); i++) {
            JSONObject st = nearStops.getJSONObject(i);
            JSONArray lines = st.optJSONArray("lines");
            if (lines == null || lines.length() == 0) continue;
            int bestIdx = -1;
            double bestD = Double.MAX_VALUE;
            for (int j = 0; j < stations.length(); j++) {
                JSONObject p = stations.getJSONObject(j);
                double d = haversine(p.optDouble("lat"), p.optDouble("lng"),
                        st.optDouble("lat"), st.optDouble("lng"));
                if (d < bestD) {
                    bestD = d;
                    bestIdx = j;
                }
            }
            if (bestIdx < 0) continue;
            JSONObject plat = stations.getJSONObject(bestIdx);
            if (bestD > 160 && !st.optString("sn").equals(plat.optString("sn"))) continue;
            JSONArray platLines = plat.getJSONArray("lines");
            for (int j = 0; j < lines.length(); j++) {
                JSONObject l = lines.getJSONObject(j);
                String key = l.optString("lineId").length() > 0 ? l.optString("lineId") : l.optString("name");
                if (seen.contains(key)) continue;
                seen.add(key);
                platLines.put(l);
            }
        }
        return stations;
    }

    private static JSONObject shapeNearby(String cityId, Map<String, String> q) throws Exception {
        JSONObject raw = ChelaileClient.nearby(cityId,
                opt(q, "lat", "38.04"), opt(q, "lng", "114.51"), "8");
        JSONArray nearSts = raw.optJSONArray("nearSts");
        JSONArray stops = new JSONArray();
        int limit = 5;
        try {
            limit = Integer.parseInt(opt(q, "limit", "5"));
        } catch (Exception ignored) {
        }
        if (nearSts != null) {
            for (int i = 0; i < Math.min(limit, nearSts.length()); i++) {
                JSONObject s = nearSts.getJSONObject(i);
                JSONObject o = new JSONObject()
                        .put("sId", s.optString("sId", ""))
                        .put("sn", s.optString("sn", ""))
                        .put("isSubway", s.optInt("isSubway") == 1);
                if (s.has("lat")) o.put("lat", s.optDouble("lat"));
                if (s.has("lng")) o.put("lng", s.optDouble("lng"));
                if (s.has("distance")) o.put("distance", s.optDouble("distance"));
                if (s.optString("physicalStId").length() > 0) o.put("physicalStId", s.optString("physicalStId"));
                if (s.optString("namesakeStId").length() > 0) o.put("namesakeStId", s.optString("namesakeStId"));
                JSONArray lines = new JSONArray();
                JSONArray ls = s.optJSONArray("lines");
                if (ls != null) for (int j = 0; j < ls.length(); j++) {
                    JSONObject lb = lineBrief(ls.getJSONObject(j));
                    if (lb != null) lines.put(lb);
                }
                o.put("lines", lines);
                JSONArray subwayLines = new JSONArray();
                JSONArray sv = s.optJSONArray("subwayV2Lines");
                if (sv != null) {
                    for (int j = 0; j < sv.length(); j++) {
                        JSONObject m = sv.getJSONObject(j);
                        JSONObject ml = m.optJSONObject("line");
                        JSONArray dirs = new JSONArray();
                        JSONArray subs = m.optJSONArray("sublines");
                        if (subs != null) {
                            for (int k = 0; k < subs.length(); k++) {
                                JSONObject sub = subs.getJSONObject(k);
                                dirs.put(new JSONObject()
                                        .put("destName", sub.optString("destName", ""))
                                        .put("firstTime", sub.optString("firstTime", ""))
                                        .put("lastTime", sub.optString("lastTime", "")));
                            }
                        }
                        subwayLines.put(new JSONObject()
                                .put("name", ml == null ? "" : ml.optString("lineName", ""))
                                .put("shortName", ml == null ? "" : ml.optString("shortName", ""))
                                .put("color", ml == null ? "" : ml.optString("bgColor", ""))
                                .put("directions", dirs));
                    }
                }
                o.put("subwayLines", subwayLines);
                stops.put(o);
            }
        }
        return new JSONObject().put("stops", stops).put("source", "live");
    }
}
