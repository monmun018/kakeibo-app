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

    @Value("${app.bank-imports.mongo.username:}")
    private String username;

    @Value("${app.bank-imports.mongo.password:}")
    private String password;

    @Value("${app.bank-imports.mongo.auth-source:admin}")
    private String authSource;

    @Value("${app.bank-imports.mongo.connect-timeout-ms:5000}")
    private int connectTimeoutMs;

    @Value("${app.bank-imports.mongo.socket-timeout-ms:10000}")
    private int socketTimeoutMs;

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public MongoClient mongoClient() {
        ConnectionString connectionString = new ConnectionString(mongoUri);
        MongoClientSettings.Builder settingsBuilder =
                MongoClientSettings.builder().applyConnectionString(connectionString);

        if (connectionString.getCredential() == null
                && username != null
                && !username.isBlank()
                && password != null
                && !password.isBlank()) {
            String authDb = (authSource != null && !authSource.isBlank()) ? authSource : "admin";
            com.mongodb.MongoCredential credential =
                    com.mongodb.MongoCredential.createCredential(
                            username.trim(), authDb, password.toCharArray());
            settingsBuilder.credential(credential);
        }

        settingsBuilder.applyToSocketSettings(
                builder ->
                        builder
                                .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
                                .readTimeout(socketTimeoutMs, TimeUnit.MILLISECONDS));

        return MongoClients.create(settingsBuilder.build());
    }

    @Bean
    @ConditionalOnMissingBean
    public MongoDatabase mongoDatabase(MongoClient mongoClient) {
        return mongoClient.getDatabase(databaseName);
    }
}
