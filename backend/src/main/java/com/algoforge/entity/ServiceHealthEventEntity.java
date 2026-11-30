package com.algoforge.entity;

import com.algoforge.enums.ServiceHealthStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "service_health_events")
public class ServiceHealthEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "component_name", nullable = false, updatable = false, length = 64)
    private String componentName;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, updatable = false, columnDefinition = "ENUM('UP','DEGRADED','DOWN','STANDBY')")
    private ServiceHealthStatus healthStatus;

    @Column(name = "latency_ms", updatable = false)
    private Integer latencyMs;

    @Column(name = "error_message", updatable = false, length = 255)
    private String errorMessage;

    @Column(name = "checked_at_utc", nullable = false, updatable = false)
    private Instant checkedAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.checkedAtUtc == null) {
            this.checkedAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public String getComponentName() {
        return componentName;
    }

    public void setComponentName(String componentName) {
        this.componentName = componentName;
    }

    public ServiceHealthStatus getHealthStatus() {
        return healthStatus;
    }

    public void setHealthStatus(ServiceHealthStatus healthStatus) {
        this.healthStatus = healthStatus;
    }

    public Integer getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCheckedAtUtc() {
        return checkedAtUtc;
    }

    public void setCheckedAtUtc(Instant checkedAtUtc) {
        this.checkedAtUtc = checkedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ServiceHealthEventEntity that = (ServiceHealthEventEntity) o;
        return id != null && Objects.equals(id, that.id);
    }

    @Override
    public final int hashCode() {
        return this instanceof HibernateProxy p
            ? p.getHibernateLazyInitializer().getPersistentClass().hashCode()
            : getClass().hashCode();
    }

    @Override
    public String toString() {
        return "ServiceHealthEventEntity{id=" + id + ", componentName='" + componentName + "', healthStatus=" + healthStatus + ", latencyMs=" + latencyMs + "}";
    }
}
