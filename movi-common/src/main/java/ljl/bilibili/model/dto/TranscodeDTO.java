package ljl.bilibili.model.dto;

import ljl.bilibili.enums.status.TranscodeStatus;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TranscodeDTO {
    private String fileMd5;
    private String objectKeyTarget;
    private String objectKeyCover;
    private TranscodeStatus status;
}
