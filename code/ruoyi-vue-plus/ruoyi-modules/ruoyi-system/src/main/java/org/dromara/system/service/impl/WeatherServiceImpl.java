package org.dromara.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.common.core.exception.ServiceException;
import org.dromara.common.core.utils.StringUtils;
import org.dromara.system.domain.WorkspacePref;
import org.dromara.system.mapper.WorkspacePrefMapper;
import org.dromara.system.service.IWeatherService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 天气 服务实现（Open-Meteo 代理；只发经纬度，不发业务数据）
 * <p>
 * 断网/超时/接口异常 → 读 workspace_pref.weather_cache 返回上次结果并置 offline=true。
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class WeatherServiceImpl implements IWeatherService {

    private final WorkspacePrefMapper prefMapper;

    /** Open-Meteo 地址可由配置覆盖（便于内网代理 / 测试 mock） */
    private static final String DEFAULT_BASE = "https://api.open-meteo.com";
    private static final String DEFAULT_GEO = "https://geocoding-api.open-meteo.com";
    private static final String BASE = System.getProperty("mowork.weather.base", DEFAULT_BASE);
    private static final String GEO = System.getProperty("mowork.weather.geo", DEFAULT_GEO);

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern DIGITS = Pattern.compile("-?\\d+(\\.\\d+)?");

    // ==================== 对外 ====================

    @Override
    public Map<String, Object> current(Long memberId) {
        WorkspacePref p = memberId == null ? null : getOrCreate(memberId);
        return build(p);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> savePref(Long memberId, Map<String, Object> body) {
        if (memberId == null) {
            throw new ServiceException("当前登录账号未绑定成员档案，无法保存天气设置");
        }
        WorkspacePref p = getOrCreate(memberId);
        if (body != null) {
            if (body.get("weatherEnabled") != null) {
                p.setWeatherEnabled(toInt(body.get("weatherEnabled"), 1));
            }
            if (body.get("city") != null) {
                String c = String.valueOf(body.get("city")).trim();
                p.setCity(c.isEmpty() ? null : c);
            }
            if (body.get("lat") != null) {
                p.setLat(toDecimal(body.get("lat")));
            }
            if (body.get("lon") != null) {
                p.setLon(toDecimal(body.get("lon")));
            }
            if (body.get("refreshMin") != null) {
                int r = toInt(body.get("refreshMin"), 30);
                if (r != 15 && r != 30 && r != 60) {
                    throw new ServiceException("刷新间隔只能为 15 / 30 / 60 分钟");
                }
                p.setRefreshMin(r);
            }
        }
        // 改了设置 → 清缓存，下一次取数重新请求
        p.setWeatherCache(null);
        p.setWeatherCachedAt(null);
        p.setUpdatedAt(LocalDateTime.now());
        prefMapper.updateById(p);
        return build(p);
    }

    @Override
    public Map<String, Object> refresh(Long memberId) {
        if (memberId == null) {
            return build(null);
        }
        WorkspacePref p = getOrCreate(memberId);
        p.setWeatherCache(null);
        p.setWeatherCachedAt(null);
        p.setUpdatedAt(LocalDateTime.now());
        prefMapper.updateById(p);
        return build(p);
    }

    @Override
    public Map<String, Object> geocode(String name) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (StringUtils.isBlank(name)) {
            throw new ServiceException("城市名不能为空");
        }
        String q = name.trim();
        try {
            String url = GEO + "/v1/search?name=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
                + "&count=5&language=zh&format=json";
            String raw = get(url);
            List<Map<String, Object>> list = new ArrayList<>();
            Object results = JsonParser.get(raw, "results");
            if (results instanceof List<?> arr) {
                for (Object o : arr) {
                    if (o instanceof Map<?, ?> m) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("name", m.get("name"));
                        item.put("latitude", m.get("latitude"));
                        item.put("longitude", m.get("longitude"));
                        item.put("country", m.get("country"));
                        list.add(item);
                    }
                }
            }
            out.put("ok", true);
            out.put("results", list);
        } catch (Exception e) {
            log.warn("[weather] geocode 失败: {}", e.getMessage());
            out.put("ok", false);
            out.put("message", "城市查询失败（网络不可用）");
            out.put("results", List.of());
        }
        return out;
    }

    // ==================== 核心 ====================

    private WorkspacePref getOrCreate(Long memberId) {
        List<WorkspacePref> list = prefMapper.selectList(new LambdaQueryWrapper<WorkspacePref>()
            .eq(WorkspacePref::getOwnerId, memberId).last("LIMIT 1"));
        if (!list.isEmpty()) {
            return list.get(0);
        }
        WorkspacePref p = new WorkspacePref();
        p.setOwnerId(memberId);
        p.setWeatherEnabled(1);
        p.setCity("南京");
        p.setLat(new BigDecimal("32.060000"));
        p.setLon(new BigDecimal("118.800000"));
        p.setRefreshMin(30);
        p.setCreatedAt(LocalDateTime.now());
        p.setUpdatedAt(LocalDateTime.now());
        prefMapper.insert(p);
        return p;
    }

    /** 组装返回：偏好 + 天气（缓存命中 / 刷新 / 离线兜底） */
    private Map<String, Object> build(WorkspacePref p) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (p == null) {
            out.put("weatherEnabled", 1);
            out.put("city", "南京");
            out.put("lat", 32.06);
            out.put("lon", 118.80);
            out.put("refreshMin", 30);
            out.put("weather", null);
            out.put("offline", true);
            out.put("cachedAt", null);
            return out;
        }
        out.put("weatherEnabled", p.getWeatherEnabled());
        out.put("city", p.getCity());
        out.put("lat", p.getLat());
        out.put("lon", p.getLon());
        out.put("refreshMin", p.getRefreshMin());

        String cache = p.getWeatherCache();
        LocalDateTime cachedAt = p.getWeatherCachedAt();
        int refreshMin = p.getRefreshMin() == null ? 30 : p.getRefreshMin();
        boolean cacheFresh = cache != null && cachedAt != null
            && cachedAt.plusMinutes(refreshMin).isAfter(LocalDateTime.now());
        if (cacheFresh) {
            Map<String, Object> w = JsonParser.parseObject(cache);
            out.put("weather", w);
            out.put("offline", false);
            out.put("cachedAt", TS.format(cachedAt));
            return out;
        }
        // 需要刷新
        if (p.getWeatherEnabled() != null && p.getWeatherEnabled() == 0) {
            out.put("weather", cache == null ? null : JsonParser.parseObject(cache));
            out.put("offline", false);
            out.put("cachedAt", cachedAt == null ? null : TS.format(cachedAt));
            out.put("disabled", true);
            return out;
        }
        try {
            Map<String, Object> w = fetch(p);
            String json = JsonParser.toJson(w);
            p.setWeatherCache(json);
            p.setWeatherCachedAt(LocalDateTime.now());
            p.setUpdatedAt(LocalDateTime.now());
            prefMapper.updateById(p);
            out.put("weather", w);
            out.put("offline", false);
            out.put("cachedAt", TS.format(p.getWeatherCachedAt()));
        } catch (Exception e) {
            log.warn("[weather] 获取失败（进入离线兜底）: {}", e.getMessage());
            out.put("weather", cache == null ? null : JsonParser.parseObject(cache));
            out.put("offline", true);
            out.put("cachedAt", cachedAt == null ? null : TS.format(cachedAt));
            out.put("offlineMessage", "离线 · 上次结果" + (cachedAt == null ? "" : "（" + TS.format(cachedAt) + "）"));
        }
        return out;
    }

    /** 调 Open-Meteo：只发 lat/lon（不发城市名以外的任何业务数据） */
    private Map<String, Object> fetch(WorkspacePref p) throws Exception {
        BigDecimal lat = p.getLat();
        BigDecimal lon = p.getLon();
        if (lat == null || lon == null) {
            throw new ServiceException("未设置经纬度，无法获取天气");
        }
        String url = BASE + "/v1/forecast?latitude=" + lat.toPlainString() + "&longitude=" + lon.toPlainString()
            + "&current=temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,wind_direction_10m"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min"
            + "&timezone=auto&forecast_days=4";
        String raw = get(url);
        Map<String, Object> root = JsonParser.parseObject(raw);
        if (root == null) {
            throw new ServiceException("天气接口返回为空");
        }
        Map<String, Object> cur = asMap(root.get("current"));
        if (cur == null) {
            throw new ServiceException("天气接口缺少 current 字段");
        }
        Map<String, Object> daily = asMap(root.get("daily"));
        Map<String, Object> w = new LinkedHashMap<>();
        double temp = toDouble(cur.get("temperature_2m"), 0);
        double humid = toDouble(cur.get("relative_humidity_2m"), 0);
        double windSpeed = toDouble(cur.get("wind_speed_10m"), 0);
        double windDir = toDouble(cur.get("wind_direction_10m"), 0);
        int code = (int) toDouble(cur.get("weather_code"), 0);
        w.put("temp", Math.round(temp));
        w.put("condition", weatherText(code));
        w.put("windDir", windDirText(windDir));
        w.put("windLevel", windLevel(windSpeed));
        w.put("windSpeed", Math.round(windSpeed));
        w.put("humidity", Math.round(humid));
        w.put("observedAt", cur.get("time"));
        List<Map<String, Object>> days = new ArrayList<>();
        if (daily != null) {
            List<?> times = asList(daily.get("time"));
            List<?> codes = asList(daily.get("weather_code"));
            List<?> maxs = asList(daily.get("temperature_2m_max"));
            List<?> mins = asList(daily.get("temperature_2m_min"));
            for (int i = 0; i < times.size(); i++) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("date", times.get(i));
                d.put("condition", weatherText((int) toDouble(i < codes.size() ? codes.get(i) : null, 0)));
                d.put("high", Math.round(toDouble(i < maxs.size() ? maxs.get(i) : null, 0)));
                d.put("low", Math.round(toDouble(i < mins.size() ? mins.get(i) : null, 0)));
                if (days.size() < 4) {
                    days.add(d);
                }
            }
        }
        w.put("days", days);
        return w;
    }

    private String get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(5))
            .header("Accept", "application/json")
            .GET()
            .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new ServiceException("天气接口 HTTP " + resp.statusCode());
        }
        return resp.body();
    }

    // ==================== 映射 / 小工具 ====================

    /** WMO 天气代码 → 中文 */
    static String weatherText(int code) {
        if (code == 0) return "晴";
        if (code == 1 || code == 2) return "多云";
        if (code == 3) return "阴";
        if (code >= 45 && code <= 48) return "雾";
        if (code >= 51 && code <= 57) return "毛毛雨";
        if (code >= 61 && code <= 67) return "雨";
        if (code >= 71 && code <= 77) return "雪";
        if (code >= 80 && code <= 82) return "阵雨";
        if (code >= 85 && code <= 86) return "阵雪";
        if (code == 95) return "雷阵雨";
        if (code == 96 || code == 99) return "雷阵雨伴冰雹";
        return "未知";
    }

    /** 风向度 → 方位 */
    static String windDirText(double deg) {
        String[] dirs = {"北风", "东北风", "东风", "东南风", "南风", "西南风", "西风", "西北风"};
        int idx = (int) Math.round(deg / 45.0) % 8;
        return dirs[(idx + 8) % 8];
    }

    /** 风速 km/h → 蒲福风级 */
    static int windLevel(double kmh) {
        double[] limits = {1, 5, 11, 19, 28, 38, 49, 61, 74, 88, 102, 117};
        for (int i = 0; i < limits.length; i++) {
            if (kmh < limits[i]) {
                return i;
            }
        }
        return 12;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
    }

    private static List<?> asList(Object o) {
        return o instanceof List<?> l ? l : List.of();
    }

    private static double toDouble(Object o, double def) {
        if (o == null) {
            return def;
        }
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        String s = String.valueOf(o).trim();
        Matcher m = DIGITS.matcher(s);
        if (m.find()) {
            try {
                return Double.parseDouble(m.group());
            } catch (NumberFormatException ignore) {
                return def;
            }
        }
        return def;
    }

    private static int toInt(Object o, int def) {
        return (int) Math.round(toDouble(o, def));
    }

    private static BigDecimal toDecimal(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s).setScale(6, RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new ServiceException("经纬度格式非法：" + s);
        }
    }

    /** 极简 JSON（避开 Jackson 3 包名差异；只用于天气这类小对象） */
    static final class JsonParser {
        private JsonParser() {}

        static Object get(String json, String key) {
            Map<String, Object> m = parseObject(json);
            return m == null ? null : m.get(key);
        }

        static Map<String, Object> parseObject(String json) {
            if (json == null || json.isBlank()) {
                return null;
            }
            Object o = new Parser(json).parse();
            return o instanceof Map<?, ?> ? castMap(o) : null;
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> castMap(Object o) {
            return (Map<String, Object>) o;
        }

        static String toJson(Object o) {
            if (o == null) {
                return "null";
            }
            if (o instanceof String s) {
                return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
            }
            if (o instanceof Number || o instanceof Boolean) {
                return String.valueOf(o);
            }
            if (o instanceof Map<?, ?> m) {
                StringBuilder sb = new StringBuilder("{");
                boolean first = true;
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    if (!first) sb.append(',');
                    first = false;
                    sb.append(toJson(String.valueOf(e.getKey()))).append(':').append(toJson(e.getValue()));
                }
                return sb.append('}').toString();
            }
            if (o instanceof Collection<?> c) {
                StringBuilder sb = new StringBuilder("[");
                boolean first = true;
                for (Object v : c) {
                    if (!first) sb.append(',');
                    first = false;
                    sb.append(toJson(v));
                }
                return sb.append(']').toString();
            }
            return toJson(String.valueOf(o));
        }

        private static final class Parser {
            private final String s;
            private int i;

            Parser(String s) {
                this.s = s;
            }

            Object parse() {
                ws();
                if (i >= s.length()) return null;
                char c = s.charAt(i);
                if (c == '{') return obj();
                if (c == '[') return arr();
                if (c == '"') return str();
                if (c == 't' || c == 'f') return bool();
                if (c == 'n') { i += 4; return null; }
                return num();
            }

            private void ws() {
                while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
            }

            private Map<String, Object> obj() {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (i < s.length() && s.charAt(i) == '}') { i++; return m; }
                while (i < s.length()) {
                    ws();
                    String k = str();
                    ws();
                    if (i < s.length() && s.charAt(i) == ':') i++;
                    Object v = parse();
                    m.put(k, v);
                    ws();
                    if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                    if (i < s.length() && s.charAt(i) == '}') { i++; break; }
                    break;
                }
                return m;
            }

            private List<Object> arr() {
                List<Object> l = new ArrayList<>();
                i++;
                ws();
                if (i < s.length() && s.charAt(i) == ']') { i++; return l; }
                while (i < s.length()) {
                    l.add(parse());
                    ws();
                    if (i < s.length() && s.charAt(i) == ',') { i++; continue; }
                    if (i < s.length() && s.charAt(i) == ']') { i++; break; }
                    break;
                }
                return l;
            }

            private String str() {
                StringBuilder sb = new StringBuilder();
                if (i < s.length() && s.charAt(i) == '"') i++;
                while (i < s.length()) {
                    char c = s.charAt(i++);
                    if (c == '"') break;
                    if (c == '\\' && i < s.length()) {
                        char e = s.charAt(i++);
                        switch (e) {
                            case 'n' -> sb.append('\n');
                            case 't' -> sb.append('\t');
                            case 'r' -> sb.append('\r');
                            case 'u' -> {
                                if (i + 4 <= s.length()) {
                                    sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                                    i += 4;
                                }
                            }
                            default -> sb.append(e);
                        }
                    } else {
                        sb.append(c);
                    }
                }
                return sb.toString();
            }

            private Object bool() {
                if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
                i += 5;
                return Boolean.FALSE;
            }

            private Object num() {
                int start = i;
                while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '-'
                    || s.charAt(i) == '+' || s.charAt(i) == '.' || s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                    i++;
                }
                String t = s.substring(start, i);
                if (t.contains(".") || t.contains("e") || t.contains("E")) {
                    return Double.parseDouble(t);
                }
                return Long.parseLong(t);
            }
        }
    }
}