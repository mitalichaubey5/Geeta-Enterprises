package com.geeta.enterprises.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.google.cloud.Timestamp;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer firestoreTimestampCustomizer() {
        return builder -> {
            SimpleModule module = new SimpleModule();
            module.addSerializer(Timestamp.class, new StdSerializer<>(Timestamp.class) {
                @Override
                public void serialize(Timestamp value, com.fasterxml.jackson.core.JsonGenerator generator, com.fasterxml.jackson.databind.SerializerProvider provider) throws IOException {
                    generator.writeString(value.toDate().toInstant().toString());
                }
            });
            builder.modulesToInstall(module);
        };
    }
}
