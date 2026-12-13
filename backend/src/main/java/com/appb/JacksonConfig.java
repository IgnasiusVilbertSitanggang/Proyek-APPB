package com.appb;

import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.math.BigInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;

// untuk konversi objek Java menjadi JSON
@Configuration
public class JacksonConfig {
    // Bean menyesuaikan ObjectMapper yang digunakan Spring Boot.
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer bigIntegerStrings() {
        return builder -> {
            // Kirim nilai Long, long(primitif) dan bigInteger sebagai JSON String
            //  agar angka ID besar tidak kehilangan presisi di JavaScript.
            builder.serializerByType(Long.class, ToStringSerializer.instance);
            builder.serializerByType(long.class, ToStringSerializer.instance);
            builder.serializerByType(BigInteger.class, ToStringSerializer.instance);
        };
    }
}
