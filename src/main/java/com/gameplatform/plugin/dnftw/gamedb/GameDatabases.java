package com.gameplatform.plugin.dnftw.gamedb;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.function.Supplier;

/**
 * 已打开的连接源：一套游戏库的统一访问 interface。
 * <p>
 * 调用方只看到 Five Game Databases、工具库、审计身份和健康度；
 * 接管、自动解析、隧道、连接池与签名失效都是实现细节。
 */
public final class GameDatabases {

    private final DbConnection connection;
    private final GameDbManager gameDb;
    private final Supplier<String> displayNameSupplier;

    GameDatabases(DbConnection connection,
                  GameDbManager gameDb,
                  Supplier<String> displayNameSupplier) {
        this.connection = connection;
        this.gameDb = gameDb;
        this.displayNameSupplier = displayNameSupplier;
    }

    public JdbcTemplate dTaiwan() {
        return gameDb.dTaiwan(connection);
    }

    public JdbcTemplate taiwanCain() {
        return gameDb.taiwanCain(connection);
    }

    public JdbcTemplate taiwanCain2nd() {
        return gameDb.taiwanCain2nd(connection);
    }

    public JdbcTemplate taiwanBilling() {
        return gameDb.taiwanBilling(connection);
    }

    public JdbcTemplate taiwanLogin() {
        return gameDb.taiwanLogin(connection);
    }

    /** 连接源专属工具库：dnf_gm_tool / frida / 拍卖行库等 */
    public JdbcTemplate database(String name) {
        return gameDb.database(connection, name);
    }

    public String sourceKey() {
        return connection.sourceKey();
    }

    public boolean isProfile() {
        return connection.sourceKey().startsWith("profile:");
    }

    public String displayName() {
        return displayNameSupplier.get();
    }

    public boolean healthCheck() {
        return gameDb.healthCheck(connection);
    }

    public void rebuild() {
        gameDb.rebuild(connection);
    }
}
