package com.gameplatform.plugin.dnftw.gamedb;

/**
 * dnf_tw 五个游戏库的固定库名常量（单实例 compose 自带 MySQL，五库共存于同一端点）。
 * <p>
 * SQL 均不带库名前缀，依赖每库独立 JDBC URL 的 default-schema 语义（ADR-0001）。
 */
public final class GameDbs {

    public static final String D_TAIWAN = "d_taiwan";
    public static final String TAIWAN_CAIN = "taiwan_cain";
    public static final String TAIWAN_CAIN_2ND = "taiwan_cain_2nd";
    public static final String TAIWAN_BILLING = "taiwan_billing";
    public static final String TAIWAN_LOGIN = "taiwan_login";

    public static final String[] ALL = {
            D_TAIWAN, TAIWAN_CAIN, TAIWAN_CAIN_2ND, TAIWAN_BILLING, TAIWAN_LOGIN
    };

    private GameDbs() {
    }
}
