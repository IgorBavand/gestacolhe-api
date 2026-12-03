package com.obstetrics.records

import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.ClassPathResource
import org.springframework.http.CacheControl
import org.springframework.http.ContentDisposition
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Component
import org.springframework.web.server.ResponseStatusException
import java.io.IOException
import java.nio.file.Path
import java.util.Base64
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

@Component
class PrescriptionPdf(
    private val mapper: ObjectMapper,
    @Value("\${prescription.pdf.node:node}") private val node: String,
    @Value("\${prescription.pdf.directory:pdf}") directory: String
) {
    private val logger = LoggerFactory.getLogger(javaClass)
    private val script = Path.of(directory).toAbsolutePath().resolve("render.mjs")
    private val slots = Semaphore(4)
    private val logo by lazy {
        val bytes = ClassPathResource("images/logo_pdf.png").inputStream.use { it.readAllBytes() }
        "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes)
    }

    suspend fun download(prescription: Prescription): ResponseEntity<ByteArray> {
        val bytes = withContext(Dispatchers.IO) { render(prescription) }
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .contentLength(bytes.size.toLong())
            .cacheControl(CacheControl.noStore())
            .headers { headers ->
                headers.contentDisposition = ContentDisposition.attachment()
                    .filename("receita-${prescription.id}.pdf").build()
            }.body(bytes)
    }

    private fun render(prescription: Prescription): ByteArray {
        if (!slots.tryAcquire()) unavailable()
        try {
            val builder = ProcessBuilder(node, script.toString()).redirectError(ProcessBuilder.Redirect.DISCARD)
            val environment = builder.environment()
            val path = environment["PATH"]
            environment.clear()
            if (path != null) environment["PATH"] = path
            val process = builder.start()
            process.onExit().orTimeout(15, TimeUnit.SECONDS).whenComplete { _, error ->
                if (error != null) process.destroyForcibly()
            }
            try {
                process.outputStream.use { mapper.writeValue(it, mapOf("prescription" to prescription, "logo" to logo)) }
                val bytes = process.inputStream.use { it.readNBytes(MAX_PDF_BYTES + 1) }
                if (bytes.size > MAX_PDF_BYTES || !bytes.take(5).toByteArray().contentEquals(PDF_HEADER) ||
                    process.waitFor() != 0) unavailable()
                return bytes
            } finally {
                if (process.isAlive) process.destroyForcibly()
            }
        } catch (error: IOException) {
            logger.warn("Prescription PDF renderer I/O failure: {}", error.javaClass.simpleName)
            unavailable()
        } finally {
            slots.release()
        }
    }

    private fun unavailable(): Nothing =
        throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Não foi possível gerar o PDF da receita.")

    private companion object {
        const val MAX_PDF_BYTES = 8 * 1024 * 1024
        val PDF_HEADER = "%PDF-".toByteArray(Charsets.US_ASCII)
    }
}
