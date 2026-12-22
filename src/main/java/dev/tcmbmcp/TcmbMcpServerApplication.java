package dev.tcmbmcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TcmbMcpServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TcmbMcpServerApplication.class, args);
    }
}
