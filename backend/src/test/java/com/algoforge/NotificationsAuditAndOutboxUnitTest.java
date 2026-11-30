package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.NotificationPreferenceEntity;
import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.NotificationDeliveryChannel;
import com.algoforge.enums.NotificationDeliveryStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.SystemEventSeverity;
import org.junit.jupiter.api.Test;

class NotificationsAuditAndOutboxUnitTest {

    @Test
    void v10EnumsMatchDatabaseAndNotificationScopeExactly() {
        assertEquals(3, NotificationCategory.values().length);
        assertEquals(2, NotificationDeliveryChannel.values().length);
        assertEquals(4, NotificationDeliveryStatus.values().length);
        assertEquals(5, AuditActorType.values().length);
        assertEquals(3, SecurityEventSeverity.values().length);
        assertEquals(3, SecurityEventOutcome.values().length);
        assertEquals(4, SystemEventSeverity.values().length);
        assertEquals(4, ServiceHealthStatus.values().length);
        assertEquals(4, ConfigChangeDomain.values().length);
        assertEquals(8, DeploymentAuditAction.values().length);
        assertEquals(3, ExchangeChannelType.values().length);
        assertEquals(5, ExchangeChannelConnectionState.values().length);
        assertEquals(3, OutboxPublishStatus.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveAuditAndOutboxIntegrity() {
        NotificationTemplateEntity tpl = new NotificationTemplateEntity();
        assertTrue(tpl.getIsActive());
        tpl.setTemplateCode("RISK_LIMIT_HIT");
        tpl.setCategory(NotificationCategory.CRITICAL);
        assertTrue(tpl.toString().contains("RISK_LIMIT_HIT"));

        NotificationEntity notif = new NotificationEntity();
        assertFalse(notif.getIsRead());
        notif.setCategory(NotificationCategory.WARNING);
        notif.setEventSource("RISK_ENGINE");
        assertTrue(notif.toString().contains("RISK_ENGINE"));

        NotificationPreferenceEntity pref = new NotificationPreferenceEntity();
        assertTrue(pref.getInAppEnabled());
        assertTrue(pref.getWebsocketToastEnabled());
        assertEquals(NotificationCategory.INFORMATIONAL, pref.getMinSeverity());

        NotificationDeliveryAttemptEntity attempt = new NotificationDeliveryAttemptEntity();
        assertEquals((byte) 1, attempt.getAttemptNumber());

        ConfigurationChangeLogEntity cfgLog = new ConfigurationChangeLogEntity();
        assertFalse(cfgLog.getTwoFactorVerified());

        StrategyDeploymentAuditEntity deployAudit = new StrategyDeploymentAuditEntity();
        assertFalse(deployAudit.getTwoFactorVerified());

        AuditLogEntity a1 = new AuditLogEntity();
        a1.setActorType(AuditActorType.USER);
        a1.setEventType("ORDER_APPROVED");
        AuditLogEntity a2 = new AuditLogEntity();
        a2.setActorType(AuditActorType.SYSTEM);
        assertEquals(a1, a1);
        assertNotEquals(a1, a2);
        assertTrue(a1.toString().contains("ORDER_APPROVED"));

        OutboxEventEntity outbox = new OutboxEventEntity();
        assertEquals(OutboxPublishStatus.PENDING, outbox.getPublishStatus());
        assertEquals((byte) 0, outbox.getRetryCount());
        outbox.setAggregateType("ORDER");
        outbox.setEventType("ORDER_FILLED");
        assertTrue(outbox.toString().contains("PENDING"));
    }
}
