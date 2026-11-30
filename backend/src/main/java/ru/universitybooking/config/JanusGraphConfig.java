package ru.universitybooking.config;

import org.apache.tinkerpop.gremlin.driver.Client;
import org.apache.tinkerpop.gremlin.driver.Cluster;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JanusGraphConfig {

    @Bean(destroyMethod = "close")
    public Cluster gremlinCluster(@Value("${janusgraph.host}") String host, @Value("${janusgraph.port}") int port) {
        return Cluster.build()
                .addContactPoint(host)
                .port(port)
                .create();
    }

    @Bean(destroyMethod = "close")
    public Client gremlinClient(Cluster gremlinCluster) {
        return gremlinCluster.connect();
    }
}
