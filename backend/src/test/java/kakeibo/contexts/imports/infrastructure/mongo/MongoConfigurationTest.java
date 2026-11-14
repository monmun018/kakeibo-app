package kakeibo.contexts.imports.infrastructure.mongo;

import static org.assertj.core.api.Assertions.assertThat;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MongoConfigurationTest {

    @Test
    void mongoClientConfiguresExplicitCredentialsWithSpecialCharacters() {
        MongoConfiguration config = new MongoConfiguration();
        ReflectionTestUtils.setField(config, "mongoUri", "mongodb://mongo:27017");
        ReflectionTestUtils.setField(config, "databaseName", "kakeibo_test");
        ReflectionTestUtils.setField(config, "username", "kakeibo_user");
        ReflectionTestUtils.setField(config, "password", "p@ss:w/rd?#[]%secret");
        ReflectionTestUtils.setField(config, "authSource", "admin");
        ReflectionTestUtils.setField(config, "connectTimeoutMs", 3000);
        ReflectionTestUtils.setField(config, "socketTimeoutMs", 5000);

        try (MongoClient client = config.mongoClient()) {
            assertThat(client).isNotNull();
            MongoDatabase db = config.mongoDatabase(client);
            assertThat(db).isNotNull();
            assertThat(db.getName()).isEqualTo("kakeibo_test");
        }
    }

    @Test
    void mongoClientWorksWithoutCredentials() {
        MongoConfiguration config = new MongoConfiguration();
        ReflectionTestUtils.setField(config, "mongoUri", "mongodb://localhost:27017");
        ReflectionTestUtils.setField(config, "databaseName", "kakeibo");
        ReflectionTestUtils.setField(config, "username", "");
        ReflectionTestUtils.setField(config, "password", "");
        ReflectionTestUtils.setField(config, "authSource", "admin");
        ReflectionTestUtils.setField(config, "connectTimeoutMs", 1000);
        ReflectionTestUtils.setField(config, "socketTimeoutMs", 2000);

        try (MongoClient client = config.mongoClient()) {
            assertThat(client).isNotNull();
            MongoDatabase db = config.mongoDatabase(client);
            assertThat(db).isNotNull();
            assertThat(db.getName()).isEqualTo("kakeibo");
        }
    }
}
