package com.algoforge.enums;

/**
 * Envelope KMS adapter types matching {@code encrypted_api_credentials.kms_adapter_type} ENUM in V2.
 */
public enum KmsAdapterType {
    HASHICORP_VAULT,
    CLOUD_KMS,
    LOCAL_HSM_SIM
}
