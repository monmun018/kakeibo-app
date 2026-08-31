package kakeibo.contexts.imports.infrastructure.mongo;

import com.mongodb.ConnectionString;
import com.mongodb.MongoClientSettings;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MongoConfiguration {

  @Value("${app.bank-imports.mongo.uri:mongodb://localhost:27017}")
  private String mongoUri;

  @Value("${app.bank-imports.mongo.database:kakeibo}")
  private String databaseName;

  @Value("${app.bank-imports.mongo.connect-timeout-ms:5000}")
  private int connectTimeoutMs;

  @Value("${app.bank-imports.mongo.socket-timeout-ms:10000}")
  private int socketTimeoutMs;

  @Bean(destroyMethod = "close")
  @ConditionalOnMissingBean
  public MongoClient mongoClient() {
    MongoClientSettings settings =
        MongoClientSettings.builder()
            .applyConnectionString(new ConnectionString(mongoUri))
            .applyToSocketSettings(
                builder ->
                    builder
                        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                        .readTimeout(socketTimeoutMs, TimeUnit.MILLISECONDS))
            .build();
    return MongoClients.create(settings);
  }

  @Bean
  @ConditionalOnMissingBean
  public MongoDatabase mongoDatabase(MongoClient mongoClient) {
    return mongoClient.getDatabase(databaseName);
  }
}
