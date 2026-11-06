package com.example.petlog.core.auth;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Google에 보낼 nonce 해시의 형식을 고정된 입력값으로 검증합니다. */
public class GoogleSignInManagerTest {
    @Test
    public void nonceHashUsesLowercaseSha256Hex() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                GoogleSignInManager.hashNonce("abc"));
    }
}
