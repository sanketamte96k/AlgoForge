package com.algoforge.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "instrument_metadata")
public class InstrumentMetadataEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "instrument_id", nullable = false, unique = true)
    private InstrumentEntity instrument;

    @Column(name = "pair_display", nullable = false, length = 32)
    private String pairDisplay;

    @Column(name = "correlation_group", nullable = false, length = 32)
    private String correlationGroup;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "chart_hex_color", nullable = false, length = 7, columnDefinition = "CHAR(7)")
    private String chartHexColor;

    @Column(name = "price_display_decimals", nullable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte priceDisplayDecimals;

    @Column(name = "qty_display_decimals", nullable = false, columnDefinition = "TINYINT UNSIGNED")
    private Byte qtyDisplayDecimals;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.createdAtUtc == null) {
            this.createdAtUtc = now;
        }
        this.updatedAtUtc = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAtUtc = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public InstrumentEntity getInstrument() {
        return instrument;
    }

    public void setInstrument(InstrumentEntity instrument) {
        this.instrument = instrument;
    }

    public String getPairDisplay() {
        return pairDisplay;
    }

    public void setPairDisplay(String pairDisplay) {
        this.pairDisplay = pairDisplay;
    }

    public String getCorrelationGroup() {
        return correlationGroup;
    }

    public void setCorrelationGroup(String correlationGroup) {
        this.correlationGroup = correlationGroup;
    }

    public String getChartHexColor() {
        return chartHexColor;
    }

    public void setChartHexColor(String chartHexColor) {
        this.chartHexColor = chartHexColor;
    }

    public Byte getPriceDisplayDecimals() {
        return priceDisplayDecimals;
    }

    public void setPriceDisplayDecimals(Byte priceDisplayDecimals) {
        this.priceDisplayDecimals = priceDisplayDecimals;
    }

    public Byte getQtyDisplayDecimals() {
        return qtyDisplayDecimals;
    }

    public void setQtyDisplayDecimals(Byte qtyDisplayDecimals) {
        this.qtyDisplayDecimals = qtyDisplayDecimals;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    public Instant getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        InstrumentMetadataEntity that = (InstrumentMetadataEntity) o;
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
        return "InstrumentMetadataEntity{id=" + id + ", pairDisplay='" + pairDisplay + "', correlationGroup='" + correlationGroup + "'}";
    }
}
