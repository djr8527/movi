package ljl.bilibili.util;

import static org.junit.jupiter.api.Assertions.*;

class FileNameUtilTest {

    @org.junit.jupiter.api.Test
    void convertResumableToUuid() {
        String res = FileNameUtil.convertResumableToUuid("raw.mp4-6349178-1718249259964");
        System.out.println(res);
    }
}