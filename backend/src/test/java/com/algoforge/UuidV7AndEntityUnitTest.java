package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.RolePermissionId;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class UuidV7AndEntityUnitTest {

    @Test
    void uuidV7GeneratorProducesValidVersion7AndVariant2() {
        UUID first = UuidV7Generator.generate();
        UUID second = UuidV7Generator.generate();

        assertNotNull(first);
        assertNotNull(second);
        assertEquals(7, first.version());
        assertEquals(2, first.variant());
        assertEquals(7, second.version());
        assertEquals(2, second.variant());
        assertNotEquals(first, second);
    }

    @Test
    void accountStatusEnumMatchesSchemaValuesExactly() {
        assertEquals(4, AccountStatus.values().length);
        assertEquals(AccountStatus.ACTIVE, AccountStatus.valueOf("ACTIVE"));
        assertEquals(AccountStatus.LOCKED, AccountStatus.valueOf("LOCKED"));
        assertEquals(AccountStatus.DISABLED, AccountStatus.valueOf("DISABLED"));
        assertEquals(AccountStatus.PENDING_2FA, AccountStatus.valueOf("PENDING_2FA"));
    }

    @Test
    void transientEntityEqualityAndToStringAreSafe() {
        UserEntity u1 = new UserEntity();
        u1.setUsername("alice");
        UserEntity u2 = new UserEntity();
        u2.setUsername("bob");

        assertEquals(u1, u1);
        assertNotEquals(u1, u2);
        assertFalse(u1.toString().contains("passwordHash"));
        assertTrue(u1.toString().contains("alice"));

        UserRoleId ur1 = new UserRoleId(1L, 2L);
        UserRoleId ur2 = new UserRoleId(1L, 2L);
        assertEquals(ur1, ur2);
        assertEquals(ur1.hashCode(), ur2.hashCode());

        RolePermissionId rp1 = new RolePermissionId(3L, 4L);
        RolePermissionId rp2 = new RolePermissionId(3L, 4L);
        assertEquals(rp1, rp2);
        assertEquals(rp1.hashCode(), rp2.hashCode());
    }
}
