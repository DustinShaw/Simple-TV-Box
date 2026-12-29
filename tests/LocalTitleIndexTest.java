package win.movie8.tv;

import java.util.Arrays;
import java.util.List;

public final class LocalTitleIndexTest {
    public static void main(String[] args) {
        List<String> pool = Arrays.asList("肖申克的救赎", "星际穿越", "阿甘正传", "The Star", "你好世界", "", null, "肖申克的救赎");
        List<String> xs = LocalTitleIndex.suggest(pool, "xs");
        if (!xs.equals(Arrays.asList("肖申克的救赎"))) throw new AssertionError("xs: " + xs);
        List<String> x = LocalTitleIndex.suggest(pool, "x");
        if (!x.contains("肖申克的救赎") || !x.contains("星际穿越")) throw new AssertionError("x: " + x);
        List<String> ag = LocalTitleIndex.suggest(pool, "ag");
        if (!ag.contains("阿甘正传")) throw new AssertionError("ag: " + ag);
        if (!LocalTitleIndex.suggest(pool, "the").contains("The Star")) throw new AssertionError("literal: " + ag);
        List<String> digits = Arrays.asList("007", "1984", "十二生肖", "别惹麻烦");
        if (!LocalTitleIndex.suggest(digits, "0").contains("007")) throw new AssertionError("digit prefix: " + digits);
        if (!LocalTitleIndex.suggest(digits, "198").contains("1984")) throw new AssertionError("digit literal: " + digits);
        if (!LocalTitleIndex.suggest(pool, "").isEmpty()) throw new AssertionError("blank query");
        if (!LocalTitleIndex.suggest(pool, "zz").isEmpty()) throw new AssertionError("no match");

        // Typed Chinese strings (system IME) match by substring; duplicates stay deduplicated.
        List<String> cn = LocalTitleIndex.suggest(pool, "救赎");
        if (!cn.equals(Arrays.asList("肖申克的救赎"))) throw new AssertionError("cn contains: " + cn);
        if (!LocalTitleIndex.suggest(pool, "申克").contains("肖申克的救赎")) throw new AssertionError("cn middle");
        if (!LocalTitleIndex.suggest(pool, "star").contains("The Star")) throw new AssertionError("latin contains");

        // Ranking: exact first, then prefix, then substring.
        List<String> ranked = LocalTitleIndex.suggest(Arrays.asList("穿越星际", "星际穿越", "星际"), "星际");
        if (!ranked.equals(Arrays.asList("星际", "星际穿越", "穿越星际"))) throw new AssertionError("ranking: " + ranked);

        // Composing pinyin may arrive with spaces/apostrophes; initials matching stays strict prefix.
        if (!LocalTitleIndex.suggest(pool, "x s").contains("肖申克的救赎")) throw new AssertionError("spaced initials");
        if (!LocalTitleIndex.suggest(pool, "x's").contains("肖申克的救赎")) throw new AssertionError("apostrophe initials");

        // Results cap.
        List<String> many = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) many.add("星际" + i);
        if (LocalTitleIndex.suggest(many, "星际").size() != 12) throw new AssertionError("cap: " + LocalTitleIndex.suggest(many, "星际").size());
        System.out.println("LocalTitleIndexTest passed");
    }
}
