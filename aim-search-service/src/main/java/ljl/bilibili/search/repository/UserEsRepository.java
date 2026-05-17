package ljl.bilibili.search.repository;

import ljl.bilibili.search.constant.EsIndexConstant;
import ljl.bilibili.search.doc.UserDoc;
import lombok.extern.slf4j.Slf4j;
import org.elasticsearch.action.bulk.BulkItemResponse;
import org.elasticsearch.action.bulk.BulkRequest;
import org.elasticsearch.action.bulk.BulkResponse;
import org.elasticsearch.action.delete.DeleteRequest;
import org.elasticsearch.action.index.IndexRequest;
import org.elasticsearch.action.search.SearchRequest;
import org.elasticsearch.action.search.SearchResponse;
import org.elasticsearch.action.update.UpdateRequest;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.common.xcontent.XContentType;
import org.elasticsearch.index.query.QueryBuilders;
import org.elasticsearch.script.Script;
import org.elasticsearch.script.ScriptType;
import org.elasticsearch.search.builder.SearchSourceBuilder;
import org.elasticsearch.search.sort.SortOrder;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
@Slf4j
public class UserEsRepository {

    @Resource
    private RestHighLevelClient client;

    private static final String INDEX = EsIndexConstant.USER_INDEX;

    // ======== 写操作 ===========
    public void upsert(UserDoc doc) throws IOException {
        IndexRequest request = new IndexRequest(INDEX)
                .id(String.valueOf(doc.getId()))
                .source(doc.toMap(), XContentType.JSON);
        client.index(request, RequestOptions.DEFAULT);
    }

    // 部分更新（仅更新非 null 字段）
    public void partialUpdate(UserDoc doc) throws IOException {
        Map<String, Object> fields = doc.toMap();
        fields.remove("id");
        if (fields.isEmpty()) return;
        UpdateRequest request = new UpdateRequest(INDEX, String.valueOf(doc.getId()))
                .doc(fields, XContentType.JSON)
                .upsert(new IndexRequest(INDEX).id(String.valueOf(doc.getId())).source(doc.toMap(), XContentType.JSON));
        client.update(request, RequestOptions.DEFAULT);
    }

    public void bulkUpsert(List<UserDoc> docs) throws IOException {
        if (docs == null || docs.isEmpty()) return;
        BulkRequest bulkRequest = new BulkRequest();
        for (UserDoc doc : docs) {
            bulkRequest.add(new IndexRequest(INDEX)
                    .id(String.valueOf(doc.getId()))
                    .source(doc.toMap(), XContentType.JSON));
        }
        BulkResponse resp = client.bulk(bulkRequest, RequestOptions.DEFAULT);
        if (resp.hasFailures()) {
            log.error("bulkUpsert user部分失败:{}", resp.buildFailureMessage());
            retryFailedItems(resp, docs);
        }
    }

    private void retryFailedItems(BulkResponse resp, List<UserDoc> docs) {
        BulkRequest retryBulk = new BulkRequest();
        for (BulkItemResponse item : resp.getItems()) {
            if (item.isFailed()) {
                int idx = item.getItemId();
                if (idx < docs.size()) {
                    UserDoc doc = docs.get(idx);
                    retryBulk.add(new IndexRequest(INDEX)
                            .id(String.valueOf(doc.getId()))
                            .source(doc.toMap(), XContentType.JSON));
                }
            }
        }
        if (retryBulk.numberOfActions() > 0) {
            try {
                BulkResponse retryResp = client.bulk(retryBulk, RequestOptions.DEFAULT);
                if (retryResp.hasFailures()) {
                    log.error("bulkUpsert user重试仍失败:{}", retryResp.buildFailureMessage());
                } else {
                    log.info("bulkUpsert user重试成功，{} 条", retryBulk.numberOfActions());
                }
            } catch (IOException e) {
                log.error("bulkUpsert user重试IO异常", e);
            }
        }
    }

    public void delete(Long userId) throws IOException {
        client.delete(new DeleteRequest(INDEX, String.valueOf(userId)), RequestOptions.DEFAULT);
    }

    public void updateVideoCount(Long userId, int videoCount) throws IOException {
        UpdateRequest updateRequest = new UpdateRequest(INDEX, String.valueOf(userId))
                .doc(Collections.singletonMap("videoCount", videoCount));
        client.update(updateRequest, RequestOptions.DEFAULT);
    }

    public void updateFansCount(Long userId, int delta) throws IOException {
        UpdateRequest updateRequest = new UpdateRequest(INDEX, String.valueOf(userId))
                .script(new Script(ScriptType.INLINE, "painless",
                        "ctx._source.fansCount = (ctx._source.fansCount ?: 0) + params.delta",
                        Collections.singletonMap("delta", delta)));
        client.update(updateRequest, RequestOptions.DEFAULT);
    }

    // ======== 读操作 ===========
    // 关键词搜索
    public List<UserDoc> searchByKeyword(String keyword, String sortField, SortOrder sortOrder, int from, int size) throws IOException {
        SearchSourceBuilder source = new SearchSourceBuilder().query(QueryBuilders.multiMatchQuery(keyword, "nickname", "intro").analyzer("ik_smart"))
                .from(from)
                .size(size)
                .sort(sortField, sortOrder)
                .sort("id", SortOrder.DESC);
        SearchResponse resp = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return Arrays.stream(resp.getHits().getHits())
                .map(hit -> UserDoc.fromMap(hit.getSourceAsMap()))
                .collect(Collectors.toList());
    }

    // 关键词搜索总数
    public long countByKeyword(String keyword) throws IOException {
        SearchSourceBuilder source = new SearchSourceBuilder().query(QueryBuilders.multiMatchQuery(keyword, "nickname", "intro").analyzer("ik_smart")).size(0);
        SearchResponse resp = client.search(new SearchRequest(INDEX).source(source), RequestOptions.DEFAULT);
        return resp.getHits().getTotalHits().value;
    }

}
