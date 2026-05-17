package ljl.bilibili.search.repository;

import ljl.bilibili.search.constant.EsIndexConstant;
import ljl.bilibili.search.doc.VideoDoc;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.action.bulk.BulkItemResponse;
import org.elasticsearch.action.bulk.BulkRequest;
import org.elasticsearch.action.bulk.BulkResponse;
import org.elasticsearch.action.delete.DeleteRequest;
import org.elasticsearch.action.get.MultiGetItemResponse;
import org.elasticsearch.action.get.MultiGetRequest;
import org.elasticsearch.action.get.MultiGetResponse;
import org.elasticsearch.action.index.IndexRequest;
import org.elasticsearch.action.search.SearchRequest;
import org.elasticsearch.action.search.SearchResponse;
import org.elasticsearch.action.update.UpdateRequest;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.common.xcontent.XContentType;
import org.elasticsearch.index.query.BoolQueryBuilder;
import org.elasticsearch.index.query.MoreLikeThisQueryBuilder;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.index.reindex.UpdateByQueryRequest;
import org.elasticsearch.script.Script;
import org.elasticsearch.script.ScriptType;
import org.elasticsearch.search.builder.SearchSourceBuilder;
import org.elasticsearch.search.sort.SortOrder;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
@Slf4j
public class VideoEsRepository {

    @Resource
    private RestHighLevelClient client;

    private static final String INDEX = EsIndexConstant.VIDEO_INDEX;
    private static final String STATUS_PUBLISHED = "1";

    // ======== 写操作 ===========

    // 新增或全量更新
    public void upsert(VideoDoc doc) throws IOException {
        IndexRequest request = new IndexRequest(INDEX)
                .id(String.valueOf(doc.getVideoId()))
                .source(doc.toMap(), XContentType.JSON);
        client.index(request, RequestOptions.DEFAULT);
    }

    // 部分更新（仅更新非 null 字段）
    public void partialUpdate(VideoDoc doc) throws IOException {
        Map<String, Object> fields = doc.toMap();
        fields.remove("videoId");
        if (fields.isEmpty()) return;
        UpdateRequest request = new UpdateRequest(INDEX, String.valueOf(doc.getVideoId()))
                .doc(fields, XContentType.JSON)
                .upsert(new IndexRequest(INDEX).id(String.valueOf(doc.getVideoId())).source(doc.toMap(), XContentType.JSON));
        client.update(request, RequestOptions.DEFAULT);
    }

    // 批量upsert
    public void bulkUpsert(List<VideoDoc> docs) throws IOException {
        if (docs == null || docs.isEmpty()) return;
        BulkRequest bulk = new BulkRequest();
        for (VideoDoc doc : docs) {
            bulk.add(new IndexRequest(INDEX)
                    .id(String.valueOf(doc.getVideoId()))
                    .source(doc.toMap(), XContentType.JSON));
        }
        BulkResponse resp = client.bulk(bulk, RequestOptions.DEFAULT);
        if (resp.hasFailures()) {
            log.error("bulkUpsert video部分失败:{}", resp.buildFailureMessage());
            retryFailedItems(resp, docs);
        }
    }

    private void retryFailedItems(BulkResponse resp, List<VideoDoc> docs) {
        BulkRequest retryBulk = new BulkRequest();
        for (BulkItemResponse item : resp.getItems()) {
            if (item.isFailed()) {
                int idx = item.getItemId();
                if (idx < docs.size()) {
                    VideoDoc doc = docs.get(idx);
                    retryBulk.add(new IndexRequest(INDEX)
                            .id(String.valueOf(doc.getVideoId()))
                            .source(doc.toMap(), XContentType.JSON));
                }
            }
        }
        if (retryBulk.numberOfActions() > 0) {
            try {
                BulkResponse retryResp = client.bulk(retryBulk, RequestOptions.DEFAULT);
                if (retryResp.hasFailures()) {
                    log.error("bulkUpsert video重试仍失败:{}", retryResp.buildFailureMessage());
                } else {
                    log.info("bulkUpsert video重试成功，{} 条", retryBulk.numberOfActions());
                }
            } catch (IOException e) {
                log.error("bulkUpsert video重试IO异常", e);
            }
        }
    }

    // 删除
    public void delete(Long videoId) throws IOException {
        client.delete(new DeleteRequest(INDEX, String.valueOf(videoId)), RequestOptions.DEFAULT);
    }

    // 更新hotScore
    public void updateHotScore(Long videoId, float hotScore) throws IOException {
        UpdateRequest request = new UpdateRequest(INDEX, String.valueOf(videoId)).doc(Collections.singletonMap("hotScore", hotScore));
        client.update(request, RequestOptions.DEFAULT);
    }

    // 更新status
    public void updateStatus(Long videoId, String status) throws IOException {
        UpdateRequest request = new UpdateRequest(INDEX, String.valueOf(videoId)).doc(Collections.singletonMap("status", status));
        client.update(request, RequestOptions.DEFAULT);
    }

    // 更新作者名字（该作者的所有投稿视频的都需要修改）
    public void updateAllByAuthor(Long authorId, String authorName) throws IOException {
        UpdateByQueryRequest request = new UpdateByQueryRequest(INDEX);
        request.setQuery(QueryBuilders.termQuery("authorId", authorId));
        request.setScript(new Script(
                ScriptType.INLINE,
                "painless",
                "ctx._source.authorName = params.name",
                Collections.singletonMap("name", authorName)));
        request.setConflicts("proceed");

        client.updateByQuery(request, RequestOptions.DEFAULT);
    }

    // ======== 读操作 ===========

    // 关键词搜索（支持 authorId 过滤，keyword 可为空）
    public List<VideoDoc> searchByKeyword(String keyword, Long authorId,
                                          String sortField, SortOrder sortOrder,
                                          Long startTimeMillis,
                                          int from, int size) throws IOException {
        BoolQueryBuilder bool = getBoolQueryBuilder(keyword, authorId, startTimeMillis);
        SearchSourceBuilder source = new SearchSourceBuilder()
                .query(bool).from(from).size(size)
                .sort(sortField, sortOrder).sort("videoId", SortOrder.DESC);
        SearchResponse response = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return Arrays.stream(response.getHits().getHits())
                .map(hit -> VideoDoc.fromMap(hit.getSourceAsMap()))
                .collect(Collectors.toList());
    }

    // 搜索总数（支持 authorId 过滤，keyword 可为空）
    public long countByKeyword(String keyword, Long authorId, Long startTimeMillis) throws IOException {
        BoolQueryBuilder bool = getBoolQueryBuilder(keyword, authorId, startTimeMillis);
        SearchSourceBuilder source = new SearchSourceBuilder().query(bool).size(0).trackTotalHits(true);
        SearchResponse response = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return response.getHits().getTotalHits().value;
    }

    private static BoolQueryBuilder getBoolQueryBuilder(String keyword, Long authorId, Long startTimeMillis) {
        BoolQueryBuilder bool = QueryBuilders.boolQuery()
                .filter(QueryBuilders.termQuery("status", STATUS_PUBLISHED));
        if (keyword != null && !keyword.trim().isEmpty()) {
            bool.must(QueryBuilders.boolQuery()
                    .should(QueryBuilders
                            .multiMatchQuery(keyword, "title", "description", "authorName")
                            .analyzer("ik_smart").boost(2.0f))
                    .should(QueryBuilders
                            .multiMatchQuery(keyword, "title", "description", "authorName")
                            .analyzer("ik_max_word").boost(0.5f))
            );
        }
        if (authorId != null) {
            bool.filter(QueryBuilders.termQuery("authorId", authorId));
        }
        if (startTimeMillis != null) {
            bool.filter(QueryBuilders.rangeQuery("publishTime").gt(startTimeMillis));
        }
        return bool;
    }

    // 按hotScore降序+searchAfter游标分页 (首页推荐+分页推荐)
    public List<VideoDoc> searchByHotScore(String category, Float lastScore, Long lastVideoId, int size) throws IOException {
        BoolQueryBuilder bool = QueryBuilders.boolQuery().filter(QueryBuilders.termQuery("status", STATUS_PUBLISHED));
        if (category != null && !category.isEmpty()) {
            bool.filter(QueryBuilders.termQuery("category", category));
        }
        SearchSourceBuilder source = new SearchSourceBuilder().query(bool).size(size)
                .sort("hotScore", SortOrder.DESC).sort("videoId", SortOrder.DESC);
        if (lastScore != null && lastVideoId != null) {
            source.searchAfter(new Object[]{lastScore, lastVideoId});
        }
        SearchResponse response = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return Arrays.stream(response.getHits().getHits())
                .map(hit -> VideoDoc.fromMap(hit.getSourceAsMap()))
                .collect(Collectors.toList());
    }

    // More Like This查询(相似推荐)
    public List<VideoDoc> moreLikeThis(Long videoId, int size) throws IOException {
        MoreLikeThisQueryBuilder.Item item = new MoreLikeThisQueryBuilder.Item(INDEX, String.valueOf(videoId));
        BoolQueryBuilder bool = QueryBuilders.boolQuery()
                .must(QueryBuilders.moreLikeThisQuery(new String[]{"title", "description", "category"}, null,
                        new MoreLikeThisQueryBuilder.Item[]{item}).minTermFreq(1).maxQueryTerms(12))
                .filter(QueryBuilders.termQuery("status", STATUS_PUBLISHED))
                .mustNot(QueryBuilders.termQuery("videoId", videoId));
        SearchSourceBuilder source = new SearchSourceBuilder().query(bool).size(size);
        SearchResponse response = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return Arrays.stream(response.getHits().getHits())
                .map(hit -> VideoDoc.fromMap(hit.getSourceAsMap()))
                .collect(Collectors.toList());
    }

    // 批量获取（排行榜补全用）
    public List<VideoDoc> batchGet(List<Long> videoIds) throws IOException {
        if (videoIds == null || videoIds.isEmpty()) return Collections.emptyList();
        MultiGetRequest request = new MultiGetRequest();

        for (Long videoId : videoIds) {
            request.add(new MultiGetRequest.Item(INDEX, String.valueOf(videoId)));
        }

        MultiGetResponse resp = client.mget(request, RequestOptions.DEFAULT);
        List<VideoDoc> result = new ArrayList<>();
        for (MultiGetItemResponse item : resp.getResponses()) {
            if (item.getResponse() != null && item.getResponse().isExists()) {
                result.add(VideoDoc.fromMap(item.getResponse().getSourceAsMap()));
            }
        }
        return result;
    }
}
