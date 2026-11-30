package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.EncryptedApiCredentialEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.KmsAdapterType;
import com.algoforge.enums.MarketDataSourceType;
import org.junit.jupiter.api.Test;

class ExchangeInstrumentsUnitTest {

    @Test
    void v2EnumsMatchDatabaseValuesExactly() {
        assertEquals(2, AssetClass.values().length);
        assertEquals(3, MarketDataSourceType.values().length);
        assertEquals(3, ContractType.values().length);
        assertEquals(2, EnvironmentMode.values().length);
        assertEquals(4, ExchangeConnectionStatus.values().length);
        assertEquals(3, KmsAdapterType.values().length);
    }

    @Test
    void safeDefaultsAndToStringNeverLeakSecretsOrVerifyContracts() {
        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExchangeSymbol("BTCUSD_PERP");
        spec.setContractType(ContractType.LINEAR);
        assertFalse(spec.getSpecVerified());
        assertEquals("STANDARD", spec.getPnlFormulaCode());

        ExchangeAccountEntity acct = new ExchangeAccountEntity();
        acct.setAccountLabel("delta-primary");
        acct.setEnvironmentMode(EnvironmentMode.SANDBOX);
        assertEquals(ExchangeConnectionStatus.DISCONNECTED, acct.getConnectionStatus());
        assertFalse(acct.getLiveTradingEnabled());
        assertFalse(acct.getWithdrawalsDisabledVerified());

        EncryptedApiCredentialEntity cred = new EncryptedApiCredentialEntity();
        cred.setKeyAlias("read-only-test");
        cred.setVaultSecretPath("secret/data/algoforge/should-not-appear");
        cred.setApiKeyLast4("9F2A");
        String repr = cred.toString();
        assertTrue(repr.contains("read-only-test"));
        assertTrue(repr.contains("9F2A"));
        assertFalse(repr.contains("vaultSecretPath"));
        assertFalse(repr.contains("should-not-appear"));

        ExchangeEntity e1 = new ExchangeEntity();
        ExchangeEntity e2 = new ExchangeEntity();
        assertEquals(e1, e1);
        assertNotEquals(e1, e2);
    }
}
