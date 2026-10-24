package com.gameplatform.plugin.dnftw.serverversion;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ServerVersionStartupScript {

    private static final String EXPECTED =
            "/usr/lib/libjemalloc32.so.2:/usr/lib/libglibc_compat.so:/dp2/libdp2pre.so:/home/neople/game/frida.so";
    private static final Pattern LOADER_LINE = Pattern.compile(
            "(?m)^(\\s*(?:exec\\s+env|env)\\s+LD_PRELOAD=)(\"[^\"]*\"|'[^']*'|\\S+)(\\s+.*)$");

    private ServerVersionStartupScript() {
    }

    public static String repair(String content) {
        Matcher matcher = LOADER_LINE.matcher(content);
        if (!matcher.find()) {
            throw new IllegalArgumentException("启动脚本缺少 LD_PRELOAD 行");
        }
        return matcher.replaceFirst(
                Matcher.quoteReplacement(matcher.group(1) + '"' + EXPECTED + '"' + matcher.group(3)));
    }

    public static boolean isCorrect(String content) {
        Matcher matcher = LOADER_LINE.matcher(content);
        return matcher.find()
                && EXPECTED.equals(matcher.group(2).replace("\"", "").replace("'", ""));
    }
}
