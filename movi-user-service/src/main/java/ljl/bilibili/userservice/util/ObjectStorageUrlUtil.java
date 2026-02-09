package ljl.bilibili.userservice.util;

import cn.hutool.core.util.RandomUtil;
import ljl.bilibili.minio.properties.MinioProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;

import static ljl.bilibili.userservice.constant.AuthConstant.DEFAULT_BASE_PATH;
import static ljl.bilibili.userservice.constant.AuthConstant.DEFAULT_SUFFIX;

@Component
public class ObjectStorageUrlUtil {

    @Resource
    private MinioProperties minioProperties;

    private static String endpoint;
    private static String bucketAvatar;
    private static String bucketBackground;

    @PostConstruct
    private void init(){
        endpoint = minioProperties.getEndpoint().replaceAll("/+$", "");
        bucketAvatar = minioProperties.getBucket().getAvatar().replaceAll("^/+", "").replaceAll("/+$", "");
        bucketBackground = minioProperties.getBucket().getBackground();
    }

    public static String generateAvatarUrl(String objectKey){
        if (endpoint == null || bucketAvatar == null || objectKey == null) {
            return null;
        }

        return generateUrl(endpoint,bucketAvatar,objectKey);
    }

    public static String generateBackgroundUrl(String objectKey){
        if (endpoint == null || bucketBackground == null || objectKey == null) {
            return null;
        }

        return generateUrl(endpoint,bucketBackground,objectKey);
    }

    public static String generateRandomAvatar(){
        return DEFAULT_BASE_PATH+ RandomUtil.randomInt(1, 9) +DEFAULT_SUFFIX;
    }

    public static String generateRandomBackground(){
        return DEFAULT_BASE_PATH+ RandomUtil.randomInt(1, 6) +DEFAULT_SUFFIX;
    }

    private static String generateUrl(String host,String bucket,String objectKey){
        return host + "/" + bucket + "/" + objectKey.replaceAll("^/+", "");
    }
}
