package win.movie8.tv;

import android.content.Context;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Builds the local title pool used by TV search suggestions: watch history,
 * past search terms and cached home-list titles. No network needed, so
 * suggestions appear instantly as the user types. Titles match by pinyin
 * initials (e.g. "xs" -> 肖申克的救赎) or by literal text, exact match first,
 * then prefix, then substring (e.g. "救赎" -> 肖申克的救赎). The remote API only
 * accepts literal keywords, so pinyin initials can only be resolved locally.
 */
final class LocalTitleIndex {
    private static final String[] SECTIONS = {"recent", "movie", "series", "variety", "anime"};
    private static final int MAX_POOL = 400;
    private static final int MAX_RESULTS = 12;

    private LocalTitleIndex() { }

    static List<String> titles(Context context) {
        Set<String> unique = new LinkedHashSet<>();
        // Search terms first: they are the most intentional titles.
        for (String term : SearchHistory.items(context)) add(unique, term);
        // Watch-history movie names next.
        for (org.json.JSONObject item : HistoryStore.items(context)) add(unique, item.optString("name", ""));
        // Cached home lists last (largest source).
        for (String section : SECTIONS)
            for (Movie movie : ListPreviewCache.read(section)) add(unique, movie.name);
        return new ArrayList<>(unique);
    }

    /** Returns up to 12 unique titles matching by initials or literal text: exact, prefix, then substring. */
    static List<String> suggest(List<String> pool, String query) {
        if (pool == null || query == null) return Collections.emptyList();
        String literal = query.trim().toLowerCase(Locale.ROOT);
        if (literal.isEmpty()) return Collections.emptyList();
        // IMEs may insert spaces or apostrophes while composing pinyin, e.g. "xiao shen".
        String compact = literal.replaceAll("[\\s'’·]", "");
        boolean hasCompact = !compact.isEmpty();
        List<String> exact = new ArrayList<>(), prefix = new ArrayList<>(), contains = new ArrayList<>();
        for (String title : pool) {
            if (title == null || title.isEmpty()) continue;
            String initials = PinyinInitials.of(title).toLowerCase(Locale.ROOT);
            String text = title.toLowerCase(Locale.ROOT);
            if (text.equals(literal) || (hasCompact && initials.equals(compact))) { if (!exact.contains(title)) exact.add(title); }
            else if (text.startsWith(literal) || (hasCompact && initials.startsWith(compact))) { if (!prefix.contains(title)) prefix.add(title); }
            else if (text.contains(literal) || (hasCompact && initials.contains(compact))) { if (!contains.contains(title)) contains.add(title); }
        }
        List<String> result = new ArrayList<>(exact);
        for (String title : prefix) { if (result.size() >= MAX_RESULTS) break; result.add(title); }
        for (String title : contains) { if (result.size() >= MAX_RESULTS) break; result.add(title); }
        return result;
    }

    private static void add(Set<String> set, String value) {
        if (value != null && !value.trim().isEmpty() && set.size() < MAX_POOL) set.add(value.trim());
    }
}
