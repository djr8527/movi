package ljl.bilibili.search.doc;

import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
public class UserDoc {
    private Long id;
    private String nickname;
    private String intro;
    private String cover;
    private Integer fansCount;
    private Integer videoCount;

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        if (id != null) map.put("id", id);
        if (nickname != null) map.put("nickname", nickname);
        if (intro != null) map.put("intro", intro);
        if (cover != null) map.put("cover", cover);
        if (fansCount != null) map.put("fansCount", fansCount);
        if (videoCount != null) map.put("videoCount", videoCount);
        return map;
    }

    public static UserDoc fromMap(Map<String, Object> map) {
        UserDoc doc = new UserDoc();
        doc.setId(toLong(map.get("id")));
        doc.setNickname((String) map.get("nickname"));
        doc.setIntro((String) map.get("intro"));
        doc.setCover((String) map.get("cover"));
        doc.setFansCount(toInt(map.get("fansCount")));
        doc.setVideoCount(toInt(map.get("videoCount")));
        return doc;
    }

    private static Long toLong(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).longValue();
        return Long.parseLong(val.toString());
    }

    private static Integer toInt(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).intValue();
        return Integer.parseInt(val.toString());
    }
}
