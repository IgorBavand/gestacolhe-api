package com.obstetricia

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@SpringBootApplication
@ConfigurationPropertiesScan
class ObstetriciaApplication

fun main(args: Array<String>) {
    runApplication<ObstetriciaApplication>(*args)
}
