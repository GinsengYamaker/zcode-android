package com.zcode.mobile;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class PairUrlTest {

    private static final String V4 = "https://zcode.z.ai/remote/v4?sid=test_sid_123&mid=machine-1&name=PC&app_version=3.17.0";

    @Test
    public void validV4IsCanonicalizedAndDropsUnknownParameters() {
        String raw = "https://zcode.z.ai/remote/v4/?utm_source=mail&sid=test_sid_123&name=My%20PC&mid=machine-1&app_version=3.17.0#fragment";
        // fragment запрещён, но неизвестные query-параметры удаляются.
        assertNull(PairUrl.parse(raw));
        String withoutFragment = raw.substring(0, raw.indexOf('#'));
        assertEquals("https://zcode.z.ai/remote/v4?sid=test_sid_123&mid=machine-1&name=My+PC&app_version=3.17.0",
                PairUrl.parse(withoutFragment));
    }

    @Test
    public void validV3RetainsHashAndDropsV4OnlyRules() {
        assertEquals("https://zcode.z.ai/remote/v3?sid=abc&mid=m&name=PC&app_version=1&hash=secret&t=1",
                PairUrl.parse("https://zcode.z.ai/remote/v3?sid=abc&hash=secret&t=1&mid=m&name=PC&app_version=1&extra=x"));
    }

    @Test
    public void rejectsWrongSchemeHostPortPathAndUserInfo() {
        assertNull(PairUrl.parse("http://zcode.z.ai/remote/v4?sid=abc"));
        assertNull(PairUrl.parse("https://zcode.z.ai.evil.example/remote/v4?sid=abc"));
        assertNull(PairUrl.parse("https://evil.example/remote/v4?sid=abc"));
        assertNull(PairUrl.parse("https://zcode.z.ai:444/remote/v4?sid=abc"));
        assertNull(PairUrl.parse("https://user@zcode.z.ai/remote/v4?sid=abc"));
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/other?sid=abc"));
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/v4?sid=abc#private"));
    }

    @Test
    public void rejectsMissingOrDuplicateSecrets() {
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/v4?mid=m"));
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/v4?sid=abc&sid=def"));
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/v3?sid=abc"));
        assertNull(PairUrl.parse("https://zcode.z.ai/remote/v3?sid=abc&hash=one&hash=two"));
    }

    @Test
    public void v4DropsLegacyHashAndTimestamp() {
        assertEquals("https://zcode.z.ai/remote/v4?sid=abc&mid=m",
                PairUrl.parse("https://zcode.z.ai/remote/v4?sid=abc&hash=old&t=old&mid=m"));
    }

    @Test
    public void extractsOnlyExpectedValues() {
        assertEquals("test_sid_123", PairUrl.extractDeviceSid(V4));
        assertEquals("machine-1", PairUrl.extractDeviceMid(V4));
        assertEquals("PC", PairUrl.extractDeviceName(V4));
        assertNull(PairUrl.extractDeviceSid(null));
        assertEquals("Компьютер", PairUrl.extractDeviceName("not a url"));
    }
}
