package ljl.bilibili.search.repository;

import ljl.bilibili.search.constant.EsIndexConstant;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cert.ocsp.Req;
import org.elasticsearch.action.index.IndexRequest;
import org.elasticsearch.action.search.SearchRequest;
import org.elasticsearch.action.search.SearchResponse;
import org.elasticsearch.client.RequestOptions;
import org.elasticsearch.client.RestHighLevelClient;
import org.elasticsearch.common.xcontent.XContentType;
import org.elasticsearch.search.builder.SearchSourceBuilder;
import org.elasticsearch.search.suggest.SuggestBuilder;
import org.elasticsearch.search.suggest.SuggestBuilders;
import org.elasticsearch.search.suggest.completion.CompletionSuggestion;
import org.springframework.stereotype.Repository;

import javax.annotation.Resource;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.stream.Collectors;

@Repository
@Slf4j
public class SuggestionEsRepository {

    @Resource
    private RestHighLevelClient client;

    private static final String INDEX = EsIndexConstant.SUGGESTION_INDEX;

    // 写入/更新联想词
    public void upsert(String keyword, int weight) throws IOException {
        Map<String, Object> doc = new HashMap<>();
        doc.put("keyword", keyword);
        Map<String, Object> suggest = new HashMap<>();
        suggest.put("input", keyword);
        suggest.put("weight", weight);

        doc.put("suggest", suggest);
        IndexRequest request = new IndexRequest(INDEX).id(keyword).source(doc, XContentType.JSON);
        client.index(request, RequestOptions.DEFAULT);
    }

    //搜索联想
    public List<String> suggest(String prefix, int size) throws IOException {
        SearchRequest request = new SearchRequest(INDEX);
        request.source(new SearchSourceBuilder().suggest(new SuggestBuilder()
                .addSuggestion("keyword-suggest", SuggestBuilders.completionSuggestion("suggest")
                        .prefix(prefix)
                        .size(size)
                        .skipDuplicates(true))));
        SearchResponse resp = client.search(request, RequestOptions.DEFAULT);
        CompletionSuggestion suggestion = resp.getSuggest().getSuggestion("keyword-suggest");
        return suggestion.getEntries().stream()
                .flatMap(entry -> entry.getOptions().stream())
                .map(option -> option.getText().string())
                .collect(Collectors.toList());
    }
}
