package ru.universitybooking.graph;

import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.tinkerpop.gremlin.driver.Client;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@Component
@RequiredArgsConstructor
public class GraphSchemaInitializer {

    private final Client gremlinClient;

    @PostConstruct
    public void initSchema() {
        try {
            String script = new ClassPathResource("graph/schema-init.groovy").getContentAsString(StandardCharsets.UTF_8);
            gremlinClient.submit(script).all().get();
            log.info("Схема JanusGraph инициализирована");
        } catch (Exception e) {
            log.warn("Инициализация схемы JanusGraph пропущена: {}", e.getMessage());
        }
    }
}
