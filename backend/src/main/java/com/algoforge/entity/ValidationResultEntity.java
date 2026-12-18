package com.algoforge.entity;

import com.algoforge.enums.ValidationOutcome;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.proxy.HibernateProxy;

@Entity
@Table(name = "validation_results")
public class ValidationResultEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "validation_run_id", nullable = false, unique = true, updatable = false)
    private ValidationRunEntity validationRun;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "strategy_version_id", nullable = false, updatable = false)
    private StrategyVersionEntity strategyVersion;

    @Enumerated(EnumType.STRING)
    @Column(name = "overall_outcome", nullable = false, columnDefinition = "ENUM('PASS','FAIL','INCOMPLETE')")
    private ValidationOutcome overallOutcome;

    @Column(name = "req_min_paper_days", nullable = false)
    private Integer reqMinPaperDays = 60;

    @Column(name = "req_min_paper_trades", nullable = false)
    private Integer reqMinPaperTrades = 50;

    @Column(name = "req_min_profit_factor", nullable = false, precision = 10, scale = 4)
    private BigDecimal reqMinProfitFactor = new BigDecimal("1.5000");

    @Column(name = "req_max_drawdown_pct", nullable = false, precision = 10, scale = 4)
    private BigDecimal reqMaxDrawdownPct = new BigDecimal("8.0000");

    @Column(name = "actual_paper_days", nullable = false)
    private Integer actualPaperDays = 0;

    @Column(name = "actual_paper_trades", nullable = false)
    private Integer actualPaperTrades = 0;

    @Column(name = "actual_profit_factor", precision = 10, scale = 4)
    private BigDecimal actualProfitFactor;

    @Column(name = "actual_max_drawdown_pct", precision = 10, scale = 4)
    private BigDecimal actualMaxDrawdownPct;

    @Column(name = "monte_carlo_p95_dd_pct", precision = 10, scale = 4)
    private BigDecimal monteCarloP95DdPct;

    @Column(name = "eligible_for_manual_live_review", nullable = false)
    private Boolean eligibleForManualLiveReview = Boolean.FALSE;

    @Column(name = "bt_profit_factor", precision = 10, scale = 4)
    private BigDecimal btProfitFactor;

    @Column(name = "bt_max_drawdown_pct", precision = 10, scale = 4)
    private BigDecimal btMaxDrawdownPct;

    @Column(name = "bt_expectancy", precision = 24, scale = 8)
    private BigDecimal btExpectancy;

    @Column(name = "bt_total_trades")
    private Integer btTotalTrades;

    @Column(name = "oos_profit_factor", precision = 10, scale = 4)
    private BigDecimal oosProfitFactor;

    @Column(name = "oos_max_drawdown_pct", precision = 10, scale = 4)
    private BigDecimal oosMaxDrawdownPct;

    @Column(name = "oos_expectancy", precision = 24, scale = 8)
    private BigDecimal oosExpectancy;

    @Column(name = "oos_total_trades")
    private Integer oosTotalTrades;

    @Column(name = "wf_stability_score", precision = 10, scale = 4)
    private BigDecimal wfStabilityScore;

    @Column(name = "wf_passed_folds")
    private Integer wfPassedFolds;

    @Column(name = "wf_total_folds")
    private Integer wfTotalFolds;

    @Column(name = "paper_expectancy", precision = 24, scale = 8)
    private BigDecimal paperExpectancy;

    @Column(name = "paper_reconciled", nullable = false)
    private Boolean paperReconciled = Boolean.FALSE;

    @Column(name = "paper_critical_risk_violations", nullable = false)
    private Integer paperCriticalRiskViolations = 0;

    @Column(name = "created_at_utc", nullable = false, updatable = false)
    private Instant createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private Instant updatedAtUtc;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (this.reqMinPaperDays == null) {
            this.reqMinPaperDays = 60;
        }
        if (this.reqMinPaperTrades == null) {
            this.reqMinPaperTrades = 50;
        }
        if (this.reqMinProfitFactor == null) {
            this.reqMinProfitFactor = new BigDecimal("1.5000");
        }
        if (this.reqMaxDrawdownPct == null) {
            this.reqMaxDrawdownPct = new BigDecimal("8.0000");
        }
        if (this.actualPaperDays == null) {
            this.actualPaperDays = 0;
        }
        if (this.actualPaperTrades == null) {
            this.actualPaperTrades = 0;
        }
        if (this.eligibleForManualLiveReview == null) {
            this.eligibleForManualLiveReview = Boolean.FALSE;
        }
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

    public ValidationRunEntity getValidationRun() {
        return validationRun;
    }

    public void setValidationRun(ValidationRunEntity validationRun) {
        this.validationRun = validationRun;
    }

    public StrategyVersionEntity getStrategyVersion() {
        return strategyVersion;
    }

    public void setStrategyVersion(StrategyVersionEntity strategyVersion) {
        this.strategyVersion = strategyVersion;
    }

    public ValidationOutcome getOverallOutcome() {
        return overallOutcome;
    }

    public void setOverallOutcome(ValidationOutcome overallOutcome) {
        this.overallOutcome = overallOutcome;
    }

    public Integer getReqMinPaperDays() {
        return reqMinPaperDays;
    }

    public void setReqMinPaperDays(Integer reqMinPaperDays) {
        this.reqMinPaperDays = reqMinPaperDays;
    }

    public Integer getReqMinPaperTrades() {
        return reqMinPaperTrades;
    }

    public void setReqMinPaperTrades(Integer reqMinPaperTrades) {
        this.reqMinPaperTrades = reqMinPaperTrades;
    }

    public BigDecimal getReqMinProfitFactor() {
        return reqMinProfitFactor;
    }

    public void setReqMinProfitFactor(BigDecimal reqMinProfitFactor) {
        this.reqMinProfitFactor = reqMinProfitFactor;
    }

    public BigDecimal getReqMaxDrawdownPct() {
        return reqMaxDrawdownPct;
    }

    public void setReqMaxDrawdownPct(BigDecimal reqMaxDrawdownPct) {
        this.reqMaxDrawdownPct = reqMaxDrawdownPct;
    }

    public Integer getActualPaperDays() {
        return actualPaperDays;
    }

    public void setActualPaperDays(Integer actualPaperDays) {
        this.actualPaperDays = actualPaperDays;
    }

    public Integer getActualPaperTrades() {
        return actualPaperTrades;
    }

    public void setActualPaperTrades(Integer actualPaperTrades) {
        this.actualPaperTrades = actualPaperTrades;
    }

    public BigDecimal getActualProfitFactor() {
        return actualProfitFactor;
    }

    public void setActualProfitFactor(BigDecimal actualProfitFactor) {
        this.actualProfitFactor = actualProfitFactor;
    }

    public BigDecimal getActualMaxDrawdownPct() {
        return actualMaxDrawdownPct;
    }

    public void setActualMaxDrawdownPct(BigDecimal actualMaxDrawdownPct) {
        this.actualMaxDrawdownPct = actualMaxDrawdownPct;
    }

    public BigDecimal getMonteCarloP95DdPct() {
        return monteCarloP95DdPct;
    }

    public void setMonteCarloP95DdPct(BigDecimal monteCarloP95DdPct) {
        this.monteCarloP95DdPct = monteCarloP95DdPct;
    }

    public Boolean getEligibleForManualLiveReview() {
        return eligibleForManualLiveReview;
    }

    public void setEligibleForManualLiveReview(Boolean eligibleForManualLiveReview) {
        this.eligibleForManualLiveReview = eligibleForManualLiveReview;
    }

    public Instant getCreatedAtUtc() {
        return createdAtUtc;
    }

    public Instant getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public BigDecimal getBtProfitFactor() {
        return btProfitFactor;
    }

    public void setBtProfitFactor(BigDecimal btProfitFactor) {
        this.btProfitFactor = btProfitFactor;
    }

    public BigDecimal getBtMaxDrawdownPct() {
        return btMaxDrawdownPct;
    }

    public void setBtMaxDrawdownPct(BigDecimal btMaxDrawdownPct) {
        this.btMaxDrawdownPct = btMaxDrawdownPct;
    }

    public BigDecimal getBtExpectancy() {
        return btExpectancy;
    }

    public void setBtExpectancy(BigDecimal btExpectancy) {
        this.btExpectancy = btExpectancy;
    }

    public Integer getBtTotalTrades() {
        return btTotalTrades;
    }

    public void setBtTotalTrades(Integer btTotalTrades) {
        this.btTotalTrades = btTotalTrades;
    }

    public BigDecimal getOosProfitFactor() {
        return oosProfitFactor;
    }

    public void setOosProfitFactor(BigDecimal oosProfitFactor) {
        this.oosProfitFactor = oosProfitFactor;
    }

    public BigDecimal getOosMaxDrawdownPct() {
        return oosMaxDrawdownPct;
    }

    public void setOosMaxDrawdownPct(BigDecimal oosMaxDrawdownPct) {
        this.oosMaxDrawdownPct = oosMaxDrawdownPct;
    }

    public BigDecimal getOosExpectancy() {
        return oosExpectancy;
    }

    public void setOosExpectancy(BigDecimal oosExpectancy) {
        this.oosExpectancy = oosExpectancy;
    }

    public Integer getOosTotalTrades() {
        return oosTotalTrades;
    }

    public void setOosTotalTrades(Integer oosTotalTrades) {
        this.oosTotalTrades = oosTotalTrades;
    }

    public BigDecimal getWfStabilityScore() {
        return wfStabilityScore;
    }

    public void setWfStabilityScore(BigDecimal wfStabilityScore) {
        this.wfStabilityScore = wfStabilityScore;
    }

    public Integer getWfPassedFolds() {
        return wfPassedFolds;
    }

    public void setWfPassedFolds(Integer wfPassedFolds) {
        this.wfPassedFolds = wfPassedFolds;
    }

    public Integer getWfTotalFolds() {
        return wfTotalFolds;
    }

    public void setWfTotalFolds(Integer wfTotalFolds) {
        this.wfTotalFolds = wfTotalFolds;
    }

    public BigDecimal getPaperExpectancy() {
        return paperExpectancy;
    }

    public void setPaperExpectancy(BigDecimal paperExpectancy) {
        this.paperExpectancy = paperExpectancy;
    }

    public Boolean getPaperReconciled() {
        return paperReconciled;
    }

    public void setPaperReconciled(Boolean paperReconciled) {
        this.paperReconciled = paperReconciled;
    }

    public Integer getPaperCriticalRiskViolations() {
        return paperCriticalRiskViolations;
    }

    public void setPaperCriticalRiskViolations(Integer paperCriticalRiskViolations) {
        this.paperCriticalRiskViolations = paperCriticalRiskViolations;
    }

    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        Class<?> oClass = o instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : o.getClass();
        Class<?> thisClass = this instanceof HibernateProxy p ? p.getHibernateLazyInitializer().getPersistentClass() : this.getClass();
        if (thisClass != oClass) return false;
        ValidationResultEntity that = (ValidationResultEntity) o;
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
        return "ValidationResultEntity{id=" + id + ", overallOutcome=" + overallOutcome + ", eligibleForManualLiveReview=" + eligibleForManualLiveReview + "}";
    }
}
