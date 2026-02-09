package ljl.bilibili.transcode.service;

import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.model.dto.TranscodeDTO;
import ljl.bilibili.transcode.entity.TranscodeTask;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public interface TranscodeService {

    TranscodeTask getOrCreateTranscodeTask(String fileMd5, String objectVideoSrc, Long fileSize, boolean isAsync);

    boolean executeTranscode(TranscodeTask taskEntity);

    void sendTranscodeResult(TranscodeDTO dto, String fileMd5);

    void updateDbStatus(TranscodeTask updateTask,TranscodeDTO dto,String fileMd5);

    List<TranscodeTask> getTranscodeTasksByStatus(TranscodeStatus status,Integer taskNum,Integer shardTotal,Integer shardIndex);

    void updateTranscodeStatus(String fileMd5,TranscodeStatus status);

    void updateStatus(List<TranscodeTask> tasks,TranscodeStatus status);

    int resetDeadTask();
}
