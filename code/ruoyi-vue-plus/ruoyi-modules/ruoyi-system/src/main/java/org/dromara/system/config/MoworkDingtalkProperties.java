package org.dromara.system.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Mowork 钉钉应用配置（企业内部应用）
 * <p>
 * 明文只写在本地 config/application-dev.yml（gitignore），仓库内只留占位。
 * 未配置时（clientId 为空）所有钉钉能力自动降级为「未配置」，不阻塞平台本地登录。
 */
@Data
@Component
@ConfigurationProperties(prefix = "mowork.dingtalk")
public class MoworkDingtalkProperties {

    /** 企业内部应用 AppKey（原 Client ID） */
    private String clientId;

    /** 企业内部应用 AppSecret（原 Client Secret） */
    private String clientSecret;

    /** 企业内部应用 AgentId（工作通知用） */
    private String agentId;

    /** 根部门 id，默认 1 */
    private Long rootDeptId = 1L;

    /** 钉钉 API 月调用配额（用于集成日志页配额监控与 ≥80% 告警；可按企业实际额度调整） */
    private Long monthlyQuota = 10000L;

    /**
     * 待办详情页链接（detailUrl）——钉钉自 2024-02-01 起创建工作待办必填，
     * 且只有带 detailUrl 的待办才可通过 org/tasks/query 查询（V5-4 完成回写的前提）。
     * 未配置时默认用占位地址。
     */
    private String todoDetailPcUrl = "https://mowork.example.com/work/work-order?view=work";
    private String todoDetailAppUrl = "https://mowork.example.com/work/work-order?view=work";

    /** V5-4 完成回写轮询间隔（毫秒），0 表示关闭定时轮询（默认 5 分钟） */
    private Long todoCallbackIntervalMs = 300_000L;

    /** 是否启用钉钉能力（默认按 clientId 是否配置判断） */
    public boolean isConfigured() {
        return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
    }
}