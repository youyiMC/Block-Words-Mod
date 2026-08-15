package com.youyimc.blockwords;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 敏感词匹配与替换逻辑（纯逻辑，不依赖 Minecraft，便于单元测试）。
 *
 * <p>匹配规则（完全匹配、防误报）：</p>
 * <ul>
 *   <li>包含汉字的词条：短语内所有字连续出现即命中（中文无空格，无需边界），
 *       如“傻逼”不会命中“傻大逼”或“SB”。</li>
 *   <li>其他（英文/拉丁）词条：整词匹配（如 {@code "fuck"} 不会命中 {@code "fucker"}），
 *       不区分大小写。</li>
 *   <li>含空格的词组（如 {@code "fuck you"}）：整个词组完全一致才命中，不拆分匹配。</li>
 * </ul>
 */
public class WordFilter {
    private final boolean wordMode;
    private final List<String> replacementTexts;
    private final List<Entry> entries;

    private static final class Entry {
        final String word;
        /** 非空 = 英文/词组（正则整词匹配）；空 = 中文（{@code contains} 匹配）。 */
        final Pattern pattern;

        Entry(String word, Pattern pattern) {
            this.word = word;
            this.pattern = pattern;
        }
    }

    /**
     * @param wordMode         {@code true} = 仅替换命中的词；{@code false} = 整句话替换
     * @param replacementTexts 替换文本池（随机选取）
     * @param blockedWords     敏感词/短语列表
     */
    public WordFilter(boolean wordMode, List<String> replacementTexts, List<String> blockedWords) {
        this.wordMode = wordMode;
        this.replacementTexts = List.copyOf(replacementTexts);

        List<String> words = new ArrayList<>(blockedWords);
        words.removeIf(String::isBlank);
        // 长词条优先，避免“fuck”先被替换导致“fuck you”无法再命中
        words.sort(Comparator.comparingInt(String::length).reversed());

        this.entries = new ArrayList<>(words.size());
        for (String word : words) {
            this.entries.add(containsHan(word)
                    ? new Entry(word, null)
                    : new Entry(word, compileWordPattern(word)));
        }
    }

    private static Pattern compileWordPattern(String word) {
        String quoted = Pattern.quote(word);
        // 整词边界（前后不能紧跟字母或数字），不区分大小写
        return Pattern.compile("(?i)(?<![a-z0-9])" + quoted + "(?![a-z0-9])");
    }

    /** 消息中是否包含任意敏感词。 */
    public boolean hasBlockedWord(String message) {
        if (message == null) {
            return false;
        }
        for (Entry entry : entries) {
            if (entry.pattern != null) {
                if (entry.pattern.matcher(message).find()) {
                    return true;
                }
            } else if (message.contains(entry.word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 对消息应用屏蔽。
     *
     * <p>{@code word} 模式：替换所有命中词，每个命中独立随机替换。</p>
     * <p>{@code sentence} 模式：一旦命中，整条消息替换为一个随机文本。</p>
     *
     * @param message 原始消息
     * @return 过滤后的消息；未命中时原样返回
     */
    public String filter(String message) {
        if (message == null || !hasBlockedWord(message)) {
            return message;
        }
        return wordMode ? filterWordMode(message) : randomReplacement();
    }

    private String filterWordMode(String message) {
        String result = message;
        for (Entry entry : entries) {
            if (entry.pattern != null) {
                Matcher matcher = entry.pattern.matcher(result);
                StringBuilder sb = new StringBuilder(result.length());
                while (matcher.find()) {
                    matcher.appendReplacement(sb, Matcher.quoteReplacement(randomReplacement()));
                }
                matcher.appendTail(sb);
                result = sb.toString();
            } else {
                result = replaceAll(result, entry.word);
            }
        }
        return result;
    }

    private String replaceAll(String input, String target) {
        if (target.isEmpty()) {
            return input;
        }
        StringBuilder sb = new StringBuilder(input.length());
        int from = 0;
        int idx;
        while ((idx = input.indexOf(target, from)) >= 0) {
            sb.append(input, from, idx);
            sb.append(randomReplacement());
            from = idx + target.length();
        }
        sb.append(input, from, input.length());
        return sb.toString();
    }

    private String randomReplacement() {
        if (replacementTexts.isEmpty()) {
            return "***";
        }
        return replacementTexts.get(ThreadLocalRandom.current().nextInt(replacementTexts.size()));
    }

    private static boolean containsHan(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.UnicodeScript.of(s.charAt(i)) == Character.UnicodeScript.HAN) {
                return true;
            }
        }
        return false;
    }
}
