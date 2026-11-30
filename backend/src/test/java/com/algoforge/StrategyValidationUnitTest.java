package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.entity.ValidationCheckEntity;
import com.algoforge.entity.ValidationEvidenceEntity;
import com.algoforge.entity.ValidationFailureEntity;
import com.algoforge.entity.ValidationResultEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.ApprovalDecision;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationSeverity;
import com.algoforge.enums.ValidationStage;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class StrategyValidationUnitTest {

    @Test
    void v5EnumsMatchDatabaseValuesExactly() {
        assertEquals(3, ValidationStage.values().length);
        assertEquals(3, ValidationOutcome.values().length);
        assertEquals(3, ApprovalDecision.values().length);
        assertEquals(2, ValidationSeverity.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveValidationIntegrity() {
        ValidationRunEntity run = new ValidationRunEntity();
        assertEquals(ValidationOutcome.INCOMPLETE, run.getOverallOutcome());

        ValidationResultEntity result = new ValidationResultEntity();
        assertEquals(60, result.getReqMinPaperDays());
        assertEquals(50, result.getReqMinPaperTrades());
        assertEquals(new BigDecimal("1.5000"), result.getReqMinProfitFactor());
        assertEquals(new BigDecimal("8.0000"), result.getReqMaxDrawdownPct());
        assertEquals(0, result.getActualPaperDays());
        assertEquals(0, result.getActualPaperTrades());
        assertFalse(result.getEligibleForManualLiveReview());

        ValidationCheckEntity c1 = new ValidationCheckEntity();
        c1.setCheckCode("MIN_PAPER_DAYS");
        c1.setCheckOutcome(ValidationOutcome.PASS);
        ValidationCheckEntity c2 = new ValidationCheckEntity();
        c2.setCheckCode("MAX_DD");
        c2.setCheckOutcome(ValidationOutcome.FAIL);

        assertEquals(c1, c1);
        assertNotEquals(c1, c2);
        assertTrue(c1.toString().contains("MIN_PAPER_DAYS"));

        ValidationEvidenceEntity evidence = new ValidationEvidenceEntity();
        evidence.setEvidenceType("MONTE_CARLO");
        assertTrue(evidence.toString().contains("MONTE_CARLO"));

        ValidationApprovalEntity approval = new ValidationApprovalEntity();
        approval.setApprovalDecision(ApprovalDecision.REJECTED);
        approval.setTwoFactorVerified(Boolean.FALSE);
        assertTrue(approval.toString().contains("REJECTED"));

        ValidationFailureEntity failure = new ValidationFailureEntity();
        failure.setFailureCode("PAPER_DAYS_LOW");
        failure.setSeverity(ValidationSeverity.BLOCKER);
        assertTrue(failure.toString().contains("BLOCKER"));
    }
}
