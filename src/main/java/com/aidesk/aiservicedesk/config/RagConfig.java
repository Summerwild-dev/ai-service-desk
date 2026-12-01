package com.aidesk.aiservicedesk.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.openai.OpenAiEmbeddingModel;
import org.springframework.ai.openai.OpenAiEmbeddingOptions;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration(proxyBeanMethods = false)
public class RagConfig {
    @Bean
    OpenAiEmbeddingModel ragEmbeddingModel(@Value("${rag.embedding.base-url}") String baseUrl,
                                           @Value("${rag.embedding.api-key}") String apiKey,
                                           @Value("${rag.embedding.model}") String model) {
        return OpenAiEmbeddingModel.builder().options(OpenAiEmbeddingOptions.builder()
                .baseUrl(baseUrl).apiKey(apiKey).model(model).build()).build();
    }

    /**
     * 读取知识文档
     * @param ragEmbeddingModel
     * @param files
     * @return
     * @throws IOException
     */
    @Bean
    SimpleVectorStore knowledgeVectorStore(OpenAiEmbeddingModel ragEmbeddingModel,
            @Value("classpath*:/knowledge/*.md") Resource[] files) throws IOException {
        SimpleVectorStore store = SimpleVectorStore.builder(ragEmbeddingModel).build();
        TokenTextSplitter splitter = TokenTextSplitter.builder().build();
        for (Resource file : files) {
            Document document = new Document(file.getContentAsString(StandardCharsets.UTF_8),
                    Map.of("source", file.getFilename()));
            store.add(splitter.apply(List.of(document)));
        }
        return store;
    }

    @Bean
    QuestionAnswerAdvisor knowledgeAdvisor(SimpleVectorStore store) {
        return QuestionAnswerAdvisor.builder(store)
                .searchRequest(SearchRequest.builder().topK(3).similarityThreshold(0.5).build())
                .promptTemplate(new PromptTemplate("""
                        {query}

                        业务知识库参考资料（可能为空）：
                        {question_answer_context}
                        """))
                .build();
    }
}
