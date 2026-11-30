package com.obstetrics

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class ObstetricApplication

fun main(args: Array<String>) {
    runApplication<ObstetricApplication>(*args)
}
