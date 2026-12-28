package org.dromara.system.service;

import java.util.List;
import java.util.Map;

/**
 * 工作台 服务（需求 §5：今日总览）
 */
public interface IWorkspaceService {

    /**
     * 工作台总览
     * <p>返回：serverNow / date / weekday / kpis(四 KPI) / todayList / openOverview /
     * alarmCard / reminders(提前提醒) / broadcasts(跑马灯) / weather 由 WeatherController 单独取</p>
     *
     * @param memberId 当前 member.id（可空）
     */
    Map<String, Object> overview(Long memberId);

    /** DCIM 告警卡（今日告警卡 + 可下钻列表） */
    Map<String, Object> alarmCard();

    /** 工单详情抽屉：基本信息 + 关联链路（机房→设备→项目→事项）+ 时间线 */
    Map<String, Object> itemDetail(Long workItemId);

    /** DCIM 异常接入列表（P5-6 下钻） */
    List<Map<String, Object>> alarmList();
}