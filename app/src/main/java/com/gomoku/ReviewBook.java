package com.gomoku;

import org.json.JSONException;
import org.json.JSONObject;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The eight most recent lines of this study share the analysis of common positions.
 * Only the selected line is decoded. Changing rule, setup or starting player starts a new tree. */
final class ReviewBook {
    private static final int LIMIT = 8;
    private static final int MAX_SAVED = 1_000_000;
    private final Map<String,String> pages = new LinkedHashMap<>();
    private String cache;
    private ReviewReport last;
    private int version = -1;

    static String key(List<int[]> line, int setup, boolean black, boolean renju) {
        return key(line,line.size(),setup,black,renju);
    }

    static String key(List<int[]> line,int end,int setup,boolean black,boolean renju) {
        StringBuilder key = new StringBuilder(end+7);
        key.append(renju ? 'R' : 'F').append(black ? 'B' : 'W').append(setup).append('/');
        // Lossless, one UTF-16 unit per colored intersection or pass. Numbers and notes do not affect play.
        for (int i=0; i<end; i++) key.append(Coordinates.encodeMove(line.get(i)));
        return key.toString();
    }

    boolean isEmpty() { return pages.isEmpty(); }

    void keep(ReviewReport data) {
        if (data == null || data.size == 0 || !data.changed || (data == last && version == data.size)) return;
        pages.remove(data.key);
        pages.put(data.key,data.encode());
        if (pages.size() > LIMIT) pages.remove(pages.keySet().iterator().next());
        last = data;
        version = data.size;
        cache = null;
    }

    String encode(ReviewReport current) {
        keep(current);
        // Keep even a book full of long variations readable by previous builds.
        while (cache == null && !pages.isEmpty()) {
            String encoded = new JSONObject(pages).toString();
            if (encoded.length() <= MAX_SAVED) cache = encoded;
            else pages.remove(pages.keySet().iterator().next());
        }
        return cache;
    }

    void open(String text) {
        pages.clear();
        cache = null;
        last = null;
        if (text == null || text.length() > MAX_SAVED) return;
        try {
            JSONObject data = new JSONObject(text);
            for (Iterator<String> keys = data.keys(); keys.hasNext() && pages.size() < LIMIT;) {
                String k = keys.next();
                if (k.length() <= GamePosition.LIMIT+8 && data.opt(k) instanceof String)
                    pages.put(k,data.getString(k));
            }
            // Preserve the original encoding only when no page was excluded.
            if (!pages.isEmpty() && pages.size()==data.length()) cache=text;
        } catch (JSONException bad) { pages.clear(); } // Optional results must never prevent opening a game.
    }

    ReviewReport find(List<int[]> history,int setup,boolean firstBlack,boolean renju) {
        if (pages.isEmpty()) return null;
        String path = key(history,setup,firstBlack,renju);
        int base = path.length() - (history.size()-setup);
        ReviewReport exact = ReviewReport.restore(history,setup,firstBlack,renju,pages.get(path),Integer.MAX_VALUE);
        if (exact != null) return exact;
        int longest = base;
        String source = null;
        for (Map.Entry<String,String> entry : pages.entrySet()) {
            String k = entry.getKey();
            int n = 0;
            while (n < k.length() && n < path.length() && k.charAt(n) == path.charAt(n)) n++;
            if (n >= longest) {
                source = entry.getValue();
                longest = n;
            }
        }
        return ReviewReport.restore(history,setup,firstBlack,renju,source,longest-base+1);
    }
}
