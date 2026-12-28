package org.dromara.system.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.dromara.system.config.MoworkDingtalkProperties;
import org.dromara.system.service.ITodoDoneCallbackService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * V5-4 定时轮询：钉钉待办完成 → 平台回写
 * <p>
 * 每 5 分钟跑一次（可配 {@code mowork.dingtalk.todo-callback-interval-ms}，0 关闭）。
 * 需要 {@code @EnableScheduling}（已加在 DromaraApplication）。
 */
@Slf4j
@RequiredArgsConstructor
@Component
public class TodoDoneCallbackScheduler {

    private final ITodoDoneCallbackService callbackService;
    private final MoworkDingtalkProperties props;

    @Scheduled(fixedDelayString = "${mowork.dingtalk.todo-callback-interval-ms:300000}")
    public void poll() {
        if (!props.isConfigured()) {
            return;
        }
        Long interval = props.getTodoCallbackIntervalMs();
        if (interval == null || interval <= 0) {
            return;
        }
        try {
            var r = callbackService.pollOnce(false);
            int rewritten = r.get("rewritten") == null ? 0 : (int) r.get("rewritten");
            if (rewritten > 0) {
                log.info("钉钉待办完成回写：rewritten={} matched={}", rewritten, r.get("matched"));
            }
        } catch (Exception e) {
            log.warn("钉钉待办完成回写轮询失败：{}", e.getMessage());
        }
    }
}