package ljl.bilibili.video.model.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import ljl.bilibili.enums.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum SecondUploadStatus implements BaseEnum {
    NOT_UPLOADED(0,"未上传"),
    UPLOADED(1,"已上传"),
    UPLOADING(2,"上传中");

    @JsonValue
    private final Integer code;
    private final String desc;
}
