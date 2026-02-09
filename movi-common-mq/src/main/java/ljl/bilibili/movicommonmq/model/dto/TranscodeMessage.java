package ljl.bilibili.movicommonmq.model.dto;

import lombok.Data;

@Data
public class TranscodeMessage {
    /**
     * 文件唯一标识符
     */
    private String fileMd5;

    /**
     * 源文件大小
     */
    private Long fileSize;

    /**
     * 源视频所在桶
     */
    private String bucketSource;

    /**
     * 源视频对象名
     */
    private String objectSource;
}
