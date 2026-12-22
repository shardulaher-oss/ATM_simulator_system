package atm_simulator_system;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal, dependency-free helpers for reading and writing <em>flat</em> JSON
 * objects (string, numeric or boolean values only).
 *
 * <p>The Kafka withdrawal-event schema is flat and fully controlled by this
 * application, so a compact serializer/parser is enough and avoids pulling a
 * full JSON library into an Ant/NetBeans project that has no dependency
 * manager. Nested objects and arrays are intentionally not supported.</p>
 */
public final class JsonSupport {

    private JsonSupport() { }

    /**
     * Serialize an ordered map into a JSON object. String values are quoted and
     * escaped; {@link Number}/{@link Boolean} values are written literally;
     * {@code null} becomes JSON {@code null}.
     */
    public static String toJson(Map<String, Object> fields) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escape(e.getKey())).append('"').append(':');
            Object v = e.getValue();
            if (v == null) {
                sb.append("null");
            } else if (v instanceof Number || v instanceof Boolean) {
                sb.append(v.toString());
            } else {
                sb.append('"').append(escape(v.toString())).append('"');
            }
        }
        sb.append('}');
        return sb.toString();
    }

    /**
     * Parse a flat JSON object into a map of raw values (numbers are returned as
     * their textual form; JSON {@code null} becomes a {@code null} value).
     *
     * @throws IllegalArgumentException if the text is not a flat JSON object
     */
    public static Map<String, String> parse(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        if (json == null) {
            return out;
        }
        int i = 0;
        int n = json.length();
        i = skipWs(json, i);
        if (i >= n || json.charAt(i) != '{') {
            throw new IllegalArgumentException("Not a JSON object: " + json);
        }
        i++; // consume '{'
        i = skipWs(json, i);
        if (i < n && json.charAt(i) == '}') {
            return out; // empty object
        }
        while (i < n) {
            i = skipWs(json, i);
            if (i >= n || json.charAt(i) != '"') {
                throw new IllegalArgumentException("Expected key string at index " + i + ": " + json);
            }
            StringBuilder key = new StringBuilder();
            i = readString(json, i, key);
            i = skipWs(json, i);
            if (i >= n || json.charAt(i) != ':') {
                throw new IllegalArgumentException("Expected ':' at index " + i + ": " + json);
            }
            i++; // consume ':'
            i = skipWs(json, i);
            String value;
            if (i < n && json.charAt(i) == '"') {
                StringBuilder val = new StringBuilder();
                i = readString(json, i, val);
                value = val.toString();
            } else {
                int start = i;
                while (i < n && json.charAt(i) != ',' && json.charAt(i) != '}'
                        && !Character.isWhitespace(json.charAt(i))) {
                    i++;
                }
                value = json.substring(start, i);
                if ("null".equals(value)) {
                    value = null;
                }
            }
            out.put(key.toString(), value);
            i = skipWs(json, i);
            if (i >= n) {
                break;
            }
            char c = json.charAt(i++);
            if (c == ',') {
                continue;
            }
            if (c == '}') {
                break;
            }
            throw new IllegalArgumentException("Expected ',' or '}' at index " + (i - 1) + ": " + json);
        }
        return out;
    }

    private static int skipWs(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    /**
     * Reads a JSON string beginning at the opening quote, appends the decoded
     * characters to {@code sink}, and returns the index just past the closing
     * quote.
     */
    private static int readString(String s, int i, StringBuilder sink) {
        i++; // opening quote
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') {
                return i;
            }
            if (c == '\\') {
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"':  sink.append('"');  break;
                    case '\\': sink.append('\\'); break;
                    case '/':  sink.append('/');  break;
                    case 'n':  sink.append('\n'); break;
                    case 't':  sink.append('\t'); break;
                    case 'r':  sink.append('\r'); break;
                    case 'b':  sink.append('\b'); break;
                    case 'f':  sink.append('\f'); break;
                    case 'u':
                        sink.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                        i += 4;
                        break;
                    default:   sink.append(esc);
                }
            } else {
                sink.append(c);
            }
        }
        throw new IllegalArgumentException("Unterminated string in JSON: " + s);
    }

    private static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n");  break;
                case '\r': sb.append("\\r");  break;
                case '\t': sb.append("\\t");  break;
                case '\b': sb.append("\\b");  break;
                case '\f': sb.append("\\f");  break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}
