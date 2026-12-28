package org.dromara.system.service;

import java.util.Map;

/**
 * 天气卡 服务（§5 P5-2 / §13 P13-5）
 * <p>
 * 数据源 Open-Meteo（https://api.open-meteo.com），**只发经纬度，不发任何业务数据**；
 * 结果按 owner 缓存，断网/失败时返回「离线 · 上次结果」。
 */
public interface IWeatherService {

    /**
     * 取当前登录人的工作台偏好 + 天气结果（带缓存/离线兜底）
     *
     * @param memberId 当前 member.id（null 时返回默认偏好、天气不可用）
     */
    Map<String, Object> current(Long memberId);

    /** 保存天气设置（开关/城市/经纬度/刷新间隔），并清空缓存以触发刷新 */
    Map<String, Object> savePref(Long memberId, Map<String, Object> body);

    /** 强制刷新天气（清缓存后重拉） */
    Map<String, Object> refresh(Long memberId);

    /** 城市名 → 经纬度（Open-Meteo geocoding，只发城市名） */
    Map<String, Object> geocode(String name);
}