package ljl.bilibili.search.doc;

import lombok.Data;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Data
public class VideoDoc {

    private Long videoId;
    private String title;
    private String description;
    private String category;
    private Long authorId;
    private String authorName;
    private String coverUrl;
    private String videoUrl;
    private Integer duration;
    private LocalDateTime publishTime;
    private String status;
    private Float hotScore;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        if (videoId != null) map.put("videoId", videoId);
        if (title != null) map.put("title", title);
        if (description != null) map.put("description", description);
        if (category != null) map.put("category", category);
        if (authorId != null) map.put("authorId", authorId);
        if (authorName != null) map.put("authorName", authorName);
        if (coverUrl != null) map.put("coverUrl", coverUrl);
        if (videoUrl != null) map.put("videoUrl", videoUrl);
        if (duration != null) map.put("duration", duration);
        if (publishTime != null) {
            map.put("publishTime", publishTime.format(FMT));
        }
        if (status != null) map.put("status", status);
        if (hotScore != null) map.put("hotScore", hotScore);
        return map;
    }

    public static VideoDoc fromMap(Map<String, Object> map) {
        VideoDoc doc = new VideoDoc();
        doc.setVideoId(toLong(map.get("videoId")));
        doc.setTitle((String) map.get("title"));
        doc.setDescription((String) map.get("description"));
        doc.setCategory((String) map.get("category"));
        doc.setAuthorId(toLong(map.get("authorId")));
        doc.setAuthorName((String) map.get("authorName"));
        doc.setCoverUrl((String) map.get("coverUrl"));
        doc.setVideoUrl((String) map.get("videoUrl"));
        doc.setDuration(toInt(map.get("duration")));
        Object pt = map.get("publishTime");
        if (pt != null) {
            doc.setPublishTime(LocalDateTime.parse(pt.toString(), FMT));
        }
        doc.setStatus((String) map.get("status"));
        doc.setHotScore(toFloat(map.get("hotScore")));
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

    private static Float toFloat(Object val) {
        if (val == null) return null;
        if (val instanceof Number) return ((Number) val).floatValue();
        return Float.parseFloat(val.toString());
    }
}
