package ljl.bilibili.movicommonmq.util;

public class RetryStrategy {
    private static final long[] DELAY_SECONDS = {0,10,30,60,300,600,1800};
    public static final int MAX_RETRY_TIMES = DELAY_SECONDS.length - 1;

    public static long getDelayMills(int retryCount){
        if(retryCount>=DELAY_SECONDS.length){//超过次数按照最大间隔
            return DELAY_SECONDS[DELAY_SECONDS.length-1]*1000;
        }
        return DELAY_SECONDS[retryCount]*1000;
    }
}
