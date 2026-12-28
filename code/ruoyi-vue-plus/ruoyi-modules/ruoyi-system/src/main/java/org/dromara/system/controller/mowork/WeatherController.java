package org.dromara.system.controller.mowork;

import cn.dev33.satoken.annotation.SaCheckPermission;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.web.core.BaseController;
import org.dromara.system.service.IWeatherService;
import org.dromara.system.service.impl.MoworkUserContext;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 天气卡（§5 P5-2 / §13 P13-5）
 * <p>只向 Open-Meteo 发经纬度，不发任何业务数据</p>
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/mowork/weather")
public class WeatherController extends BaseController {

    private final IWeatherService weatherService;
    private final MoworkUserContext userContext;

    /** 当前天气（带缓存；断网 offline=true 返回上次结果） */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/current")
    public R<Map<String, Object>> current() {
        return R.ok(weatherService.current(userContext.currentMemberId(null)));
    }

    /** 保存天气设置（开关/城市/经纬度/刷新间隔） */
    @SaCheckPermission("mowork:workspace:view")
    @Log(title = "天气设置", businessType = BusinessType.UPDATE)
    @PutMapping("/pref")
    public R<Map<String, Object>> savePref(@RequestBody Map<String, Object> body) {
        return R.ok(weatherService.savePref(userContext.currentMemberId(null), body));
    }

    /** 强制刷新 */
    @SaCheckPermission("mowork:workspace:view")
    @PostMapping("/refresh")
    public R<Map<String, Object>> refresh() {
        return R.ok(weatherService.refresh(userContext.currentMemberId(null)));
    }

    /** 城市名 → 经纬度 */
    @SaCheckPermission("mowork:workspace:view")
    @GetMapping("/geocode")
    public R<Map<String, Object>> geocode(@RequestParam String name) {
        return R.ok(weatherService.geocode(name));
    }
}