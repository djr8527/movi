package ljl.bilibili.video.service;
import ljl.bilibili.enums.status.TranscodeStatus;
import ljl.bilibili.video.entity.FileMetaEntity;
import ljl.bilibili.video.entity.FileUploadTaskEntity;
import ljl.bilibili.video.model.request.*;
import ljl.bilibili.video.model.response.*;

public interface UploadAndEditService {
    CheckUploadStatusResponse checkUploadStatus(CheckUploadStatusRequest request);

    void secondUpload(CheckUploadStatusRequest request);

    MultiPartInitTaskResponse initMultiPartUploadTask(MultiPartInitTaskRequest request);

    void refreshTaskUpdateTime(Long userId,Long taskId);

    ChunkUrlsResponse getPresignedUrls(ChunkUrlsRequest request);

    void merge(String uploadId, Long userId);

    boolean updateTranscodeStatus(String fileMd5, TranscodeStatus status);

    void updateMergeStatusAndTranscodeAsync(FileUploadTaskEntity taskEntity, FileMetaEntity fileMetaEntity, String uploadId);

    void publishVideoInfo(PublishOrEditVideoInfoRequest request);

    void editVideoInfo(PublishOrEditVideoInfoRequest request);

    GetVideoInfoResponse getVideoInfo(long videoId);

    void deleteVideoInfo(long videoId);

    UploadCoverResponse uploadVideoCover(UploadVideoCoverRequest request);
}
