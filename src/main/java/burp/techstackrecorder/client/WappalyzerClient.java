package burp.techstackrecorder.client;

import burp.api.montoya.http.Http;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.techstackrecorder.json.Json;
import burp.techstackrecorder.model.Technology;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Minimal client for the Wappalyzer v2 lookup API
 * (https://api.wappalyzer.com/v2/lookup/).
 *
 * Per the BApp Store acceptance criteria, requests are issued through
 * Burp's own {@link Http#issueHttpRequest(HttpRequest)} rather than
 * {@code java.net.URL} or another HTTP client, so the request honors the
 * user's configured upstream proxy, TLS settings, and session handling
 * rules.
 */
public final class WappalyzerClient {

    private static final String API_HOST = "api.wappalyzer.com";
    private static final int API_PORT = 443;

    private final Http http;

    public WappalyzerClient(Http http) {
        this.http = http;
    }

    /**
     * Looks up the technology stack for the given target URL.
     *
     * @param targetUrl a fully qualified URL, e.g. https://example.com
     * @param apiKey    the user's Wappalyzer API key, configured in the
     *                  extension's settings tab.
     * @throws WappalyzerApiException if the API key is missing/invalid,
     *                                 the request fails, or the response
     *                                 cannot be parsed
     */
    public List<Technology> lookup(String targetUrl, String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new WappalyzerApiException("No Wappalyzer API key configured. Set one in the Tech Stack Recorder tab.");
        }

        String encodedUrl = urlEncode(targetUrl);
        String path = "/v2/lookup/?urls=" + encodedUrl;

        HttpService service = HttpService.httpService(API_HOST, API_PORT, true);

        HttpRequest request = HttpRequest.httpRequest()
                .withService(service)
                .withMethod("GET")
                .withPath(path)
                .withAddedHeader("x-api-key", apiKey)
                .withAddedHeader("Accept", "application/json")
                .withAddedHeader("Host", API_HOST);

        HttpRequestResponse requestResponse;
        try {
            requestResponse = http.sendRequest(request);
        } catch (RuntimeException e) {
            throw new WappalyzerApiException("Failed to reach the Wappalyzer API: " + e.getMessage(), e);
        }

        HttpResponse response = requestResponse.response();
        if (response == null) {
            throw new WappalyzerApiException("No response received from the Wappalyzer API (request may have timed out).");
        }

        int statusCode = response.statusCode();
        String body = response.bodyToString();

        if (statusCode == 401 || statusCode == 403) {
            throw new WappalyzerApiException("Wappalyzer API rejected the request (HTTP " + statusCode + "). Check that your API key is valid.");
        }
        if (statusCode == 429) {
            throw new WappalyzerApiException("Wappalyzer API rate limit exceeded (HTTP 429). Try again later.");
        }
        if (statusCode != 200) {
            throw new WappalyzerApiException("Wappalyzer API returned HTTP " + statusCode + ": " + truncate(body, 300));
        }

        return parseTechnologies(body, targetUrl);
    }

    @SuppressWarnings("unchecked")
    private List<Technology> parseTechnologies(String body, String targetUrl) {
        Object parsed;
        try {
            parsed = Json.parse(body);
        } catch (RuntimeException e) {
            throw new WappalyzerApiException("Could not parse Wappalyzer API response: " + e.getMessage(), e);
        }

        // The API returns a JSON array, one object per requested URL.
        Map<String, Object> entryForUrl = null;
        if (parsed instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    entryForUrl = (Map<String, Object>) map;
                    break;
                }
            }
        } else if (parsed instanceof Map<?, ?> map) {
            // Defensive: tolerate a bare object too, in case of API changes.
            entryForUrl = (Map<String, Object>) map;
        }

        if (entryForUrl == null) {
            throw new WappalyzerApiException("Unexpected Wappalyzer API response shape for " + targetUrl);
        }

        Object errorObj = entryForUrl.get("error");
        if (errorObj != null) {
            throw new WappalyzerApiException("Wappalyzer API error for " + targetUrl + ": " + errorObj);
        }

        Object techsObj = entryForUrl.get("technologies");
        List<Technology> result = new ArrayList<>();
        if (!(techsObj instanceof List<?> techs)) {
            // Valid response, just nothing detected yet (e.g. crawl pending).
            return result;
        }

        for (Object techObj : techs) {
            if (!(techObj instanceof Map<?, ?> rawMap)) {
                continue;
            }
            Map<String, Object> techMap = (Map<String, Object>) rawMap;
            String slug = stringOrNull(techMap.get("slug"));
            String name = stringOrNull(techMap.get("name"));
            List<String> versions = stringList(techMap.get("versions"));
            List<String> categories = categoryNames(techMap.get("categories"));
            Long confirmedAt = longOrNull(techMap.get("confirmedAt"));
            result.add(new Technology(slug, name, versions, categories, confirmedAt));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private List<String> categoryNames(Object categoriesObj) {
        List<String> names = new ArrayList<>();
        if (categoriesObj instanceof List<?> categories) {
            for (Object catObj : categories) {
                if (catObj instanceof Map<?, ?> catMap) {
                    Object name = catMap.get("name");
                    if (name != null) {
                        names.add(String.valueOf(name));
                    }
                } else if (catObj instanceof String s) {
                    names.add(s);
                }
            }
        }
        return names;
    }

    private static List<String> stringList(Object o) {
        List<String> result = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    private static String stringOrNull(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static Long longOrNull(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        return null;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }

    private static String urlEncode(String value) {
        try {
            return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
        } catch (RuntimeException e) {
            return value;
        }
    }

    public static final class WappalyzerApiException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public WappalyzerApiException(String message) {
            super(message);
        }

        public WappalyzerApiException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
