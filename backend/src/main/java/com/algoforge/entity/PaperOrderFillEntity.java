package com.algoforge.entity;

import com.algoforge.common.persistence.UuidV7Generator;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
    name = "paper_order_fills",
    uniqueConstraints = @UniqueConstraint(name = "uq_pof_order_seq", columnNames = {"paper_order_id", "fill_sequence"})
)
public class PaperOrderFillEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "external_uuid", nullable = false, unique = true, updatable = false, columnDefinition = "BINARY(16)")
    private UUID externalUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paper_order_id", nullable = false, updatable = false)
    private PaperOrderEntity paperOrder;

    @Column(name = "fill_sequence", nullable = false, updatable = false, columnDefinition = "SMALLINT UNSIGNED")
    private Short fillSequence;

    @Column(name = "fill_qty", nullable = false, updatable = false, precision = 28, scale = 12)
    private BigDecimal fillQty;

    @Column(name = "fill_price", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal fillPrice;

    @Column(name = "simulated_fee", nullable = false, updatable = false, precision = 24, scale = 8)
    private BigDecimal simulatedFee;

    @Column(name = "simulated_slippage_bps", nullable = false, updatable = false, precision = 12, scale = 6)
    private BigDecimal simulatedSlippageBps;

    @Column(name = "filled_at_utc", nullable = false, updatable = false)
    private Instant filledAtUtc;

    @PrePersist
    protected void onCreate() {
        if (this.externalUuid == null) {
            this.externalUuid = UuidV7Generator.generate();
        }
        if (this.filledAtUtc == null) {
            this.filledAtUtc = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getExternalUuid() {
        return externalUuid;
    }

    public void setExternalUuid(UUID externalUuid) {
        this.externalUuid = externalUuid;
    }

    public PaperOrderEntity getPaperOrder() {
        return paperOrder;
    }

    public void setPaperOrder(PaperOrderEntity paperOrder) {
        this.paperOrder = paperOrder;
    }

    public Short getFillSequence() {
        return fillSequence;
    }

    public void setFillSequence(Short fillSequence) {
        this.fillSequence = fillSequence;
    }

    public BigDecimal getFillQty() {
        return fillQty;
    }

    public void setFillQty(BigDecimal fillQty) {
        this.fillQty = fillQty;
    }

    public BigDecimal getFillPrice() {
        return fillPrice;
    }

    public void setFillPrice(BigDecimal fillPrice) {
        this.fillPrice = fillPrice;
    }

    public BigDecimal getSimulatedFee() {
        return simulatedFee;
    }

    public void setSimulatedFee(BigDecimal simulatedFee) {
        this.simulatedFee = simulatedFee;
    }

    public BigDecimal getSimulatedSlippageBps() {
        return simulatedSlippageBps;
    }

    public void setSimulatedSlippageBps(BigDecimal simulatedSlippageBps) {
        this.simulatedSlippageBps = simulatedSlippageBps;
    }

    public Instant getFilledAtUtc() {
        return filledAtUtc;
    }

    public void setFilledAtUtc(Instant filledAtUtc) {
        this.filledAtUtc = filledAtUtc;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        PaperOrderFillEntity that = (PaperOrderFillEntity) o;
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
        return "PaperOrderFillEntity{id=" + id + ", fillSequence=" + fillSequence + ", fillQty=" + fillQty + ", fillPrice=" + fillPrice + "}";
    }
}
