package com.esl.service.tts;

import com.esl.dao.repository.TtsPublishQueueRepository;
import com.esl.entity.TtsPublishQueue;
import com.esl.service.rest.*;
import com.esl.util.TtsTextUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TtsPublisherServiceTest {

    @Mock TtsPublishQueueRepository repository;
    @Mock R2StorageService r2StorageService;
    @Mock SpeechWorkerService speechWorkerService;
    @Mock CloudflareAIService cloudflareAIService;
    @Mock ReplicateAIService replicateAIService;
    @Mock AzureTtsService azureTtsService;
    @Mock FishSpeechService fishSpeechService;
    @Mock LocalAiService localAiService;

    // Direct (same-thread) executor so publishAsync tasks run synchronously in tests
    ExecutorService directExecutor = new AbstractExecutorService() {
        public void execute(Runnable r) { r.run(); }
        public void shutdown() {}
        public List<Runnable> shutdownNow() { return List.of(); }
        public boolean isShutdown() { return false; }
        public boolean isTerminated() { return false; }
        public boolean awaitTermination(long t, TimeUnit u) { return true; }
    };

    TtsPublisherService service;

    @BeforeEach
    @SuppressWarnings({"unchecked", "null"})
    void setUp() {
        var transactionTemplate = mock(TransactionTemplate.class, withSettings().lenient());
        doAnswer(invocation -> {
            var callback = (Consumer<TransactionStatus>) invocation.getArgument(0);
            callback.accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());

        service = new TtsPublisherService(
                transactionTemplate,
                repository,
                r2StorageService,
                speechWorkerService,
                cloudflareAIService,
                replicateAIService,
                azureTtsService,
                fishSpeechService,
                localAiService,
                directExecutor
        );
        ReflectionTestUtils.setField(service, "ttsProvider", TtsPublisherService.PROVIDER_SPEECH_WORKER);
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_SPEECH_WORKER);
        ReflectionTestUtils.setField(service, "defaultTtsVersion", "v1");
        ReflectionTestUtils.setField(service, "backoffSeconds", 60);
        ReflectionTestUtils.setField(service, "maxAttempts", 288);
        ReflectionTestUtils.setField(service, "ttsVoice", "");
        ReflectionTestUtils.setField(service, "batchSize", 100);
    }

    // --- publishAsync tests ---

    @Test
    void publishAsync_shouldSkipWhenR2NotConfigured() {
        when(r2StorageService.isConfigured()).thenReturn(false);

        service.publishAsync(List.of("cat", "dog"));

        verify(speechWorkerService, never()).generate(any());
        verify(repository, never()).save(any());
    }

    @Test
    void publishAsync_shouldPublishAllContentsInParallel() {
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(r2StorageService.exists(anyString())).thenReturn(false);

        var response = speechWorkerResponse();
        when(speechWorkerService.generate(any(SpeechWorkerService.GenerateRequest.class))).thenReturn(response);

        service.publishAsync(List.of("cat", "dog"));

        // 2 items × 2 variants = 4 uploads
        verify(r2StorageService, times(4)).putBytes(anyString(), any(byte[].class), anyString());
        verify(repository, never()).save(any());
    }

    @Test
    void publishAsync_shouldSkipAlreadyExistingArtifacts() {
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(r2StorageService.exists(anyString())).thenReturn(true);

        service.publishAsync(List.of("cat"));

        verify(speechWorkerService, never()).generate(any());
        verify(repository, never()).save(any());
    }

    @Test
    void publishAsync_shouldSaveFailedQueueEntryOnError() {
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(speechWorkerService.generate(any())).thenThrow(new RuntimeException("boom"));

        service.publishAsync(List.of("cat"));

        var captor = ArgumentCaptor.forClass(TtsPublishQueue.class);
        verify(repository).save(captor.capture());
        var saved = captor.getValue();
        assertEquals(TtsPublishQueue.STATUS_FAILED, saved.getStatus());
        assertEquals(1, saved.getAttemptCount());
        assertNotNull(saved.getNextAttemptAt());
        assertEquals("cat", saved.getContent());
    }

    // --- processQueue tests ---

    @Test
    void processQueue_shouldSkipWhenR2NotConfigured() {
        when(r2StorageService.isConfigured()).thenReturn(false);

        service.processQueue();

        verify(repository, never()).findNext(any(Date.class), anyInt(), any());
    }

    @Test
    void processQueue_shouldOnlyPickUpFailedItems() {
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any())).thenReturn(List.of());

        service.processQueue();

        verify(repository).findNext(any(Date.class), anyInt(), any());
    }

    @Test
    void processQueue_shouldDeleteWhenArtifactsExist() {
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(true);

        service.processQueue();

        verify(repository).deleteById(1L);
        verify(speechWorkerService, never()).generate(any());
    }

    @Test
    void processQueue_shouldPublishAndDeleteWhenMissingArtifacts() {
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);

        when(speechWorkerService.generate(any(SpeechWorkerService.GenerateRequest.class))).thenReturn(speechWorkerResponse());

        service.processQueue();

        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), anyString());
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldBuildDeterministicAudioKeysFromNormalizedText() {
        var item = createItem();
        item.setContent("Hello world.");

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);

        when(speechWorkerService.generate(any(SpeechWorkerService.GenerateRequest.class))).thenReturn(speechWorkerResponse());

        service.processQueue();

        var normalText = TtsTextUtil.normalize("Hello world.");
        var punctText = TtsTextUtil.normalize(TtsTextUtil.toPunctuationText(normalText));
        var normalHash = TtsTextUtil.sha256Hex(normalText);
        var punctHash = TtsTextUtil.sha256Hex(punctText);

        var normalExpectedKey = TtsAudioKeyBuilder.buildAudioKey("v1", normalText, normalHash);
        var punctExpectedKey = TtsAudioKeyBuilder.buildAudioKey("v1", punctText, punctHash);

        verify(r2StorageService).putBytes(eq(normalExpectedKey), any(byte[].class), anyString());
        verify(r2StorageService).putBytes(eq(punctExpectedKey), any(byte[].class), anyString());
    }

    @Test
    void processQueue_shouldMarkFailedOnError() {
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(speechWorkerService.generate(any())).thenThrow(new RuntimeException("boom"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertNotNull(item.getNextAttemptAt());
        assertTrue(item.getAttemptCount() > 0);
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldUseCloudflareWhenQueueProviderIsCloudflareAura2() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_CLOUDFLARE_AURA2);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(cloudflareAIService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(cloudflareAIService.textToSpeech(anyString())).thenReturn("audio-data".getBytes());

        service.processQueue();

        verify(cloudflareAIService, times(2)).textToSpeech(anyString());
        verify(speechWorkerService, never()).generate(any());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldMarkFailedWhenCloudflareErrors() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_CLOUDFLARE_AURA2);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(cloudflareAIService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(cloudflareAIService.textToSpeech(anyString()))
                .thenThrow(new RuntimeException("Cloudflare AI call failed: 400"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertNotNull(item.getNextAttemptAt());
        assertTrue(item.getAttemptCount() > 0);
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldUseAzureWhenQueueProviderIsAzureTts() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_AZURE_TTS);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(azureTtsService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(azureTtsService.textToSpeech(anyString())).thenReturn("audio-data".getBytes());

        service.processQueue();

        verify(azureTtsService, times(2)).textToSpeech(anyString());
        verify(speechWorkerService, never()).generate(any());
        verify(cloudflareAIService, never()).textToSpeech(anyString());
        verify(replicateAIService, never()).inworldTextToSpeech(anyString());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldMarkFailedWhenAzureErrors() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_AZURE_TTS);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(azureTtsService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(azureTtsService.textToSpeech(anyString()))
                .thenThrow(new RuntimeException("Azure TTS error: 401"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertNotNull(item.getNextAttemptAt());
        assertTrue(item.getAttemptCount() > 0);
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldSkipWhenAzureNotConfigured() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_AZURE_TTS);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(azureTtsService.isConfigured()).thenReturn(false);

        service.processQueue();

        verify(repository, never()).findNext(any(Date.class), anyInt(), any());
        verify(azureTtsService, never()).textToSpeech(anyString());
    }

    @Test
    void processQueue_shouldDefaultToSpeechWorkerProvider() {
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);

        var response = new SpeechWorkerService.GenerateResponse();
        response.audioBase64 = Base64.getEncoder().encodeToString("hello".getBytes());
        response.mimeType = "audio/mpeg";
        when(speechWorkerService.generate(any(SpeechWorkerService.GenerateRequest.class))).thenReturn(response);

        service.processQueue();

        verify(speechWorkerService, times(2)).generate(any());
        verify(cloudflareAIService, never()).textToSpeech(anyString());
    }

    @Test
    void processQueue_shouldUseInworldWhenQueueProviderIsInworldTts() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_INWORLD_TTS);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(replicateAIService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(replicateAIService.inworldTextToSpeech(anyString())).thenReturn("audio-data".getBytes());

        service.processQueue();

        verify(replicateAIService, times(2)).inworldTextToSpeech(anyString());
        verify(speechWorkerService, never()).generate(any());
        verify(cloudflareAIService, never()).textToSpeech(anyString());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldSkipWhenInworldProviderNotConfigured() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_INWORLD_TTS);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(replicateAIService.isConfigured()).thenReturn(false);

        service.processQueue();

        verify(repository, never()).findNext(any(Date.class), anyInt(), any());
    }

    @Test
    void processQueue_shouldPublishEvenWhenArtifactsExistWhenForceReplaceAudio() {
        var item = createItem();
        item.setForceReplaceAudio(true);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));

        var response = new SpeechWorkerService.GenerateResponse();
        response.audioBase64 = Base64.getEncoder().encodeToString("hello".getBytes());
        response.mimeType = "audio/mpeg";
        when(speechWorkerService.generate(any(SpeechWorkerService.GenerateRequest.class))).thenReturn(response);

        service.processQueue();

        verify(r2StorageService, never()).exists(anyString());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), anyString());
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldUseFishSpeechWhenQueueProviderIsFishSpeech() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_FISH_SPEECH);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(fishSpeechService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(fishSpeechService.textToSpeech(anyString())).thenReturn("audio-data".getBytes());

        service.processQueue();

        verify(fishSpeechService, times(2)).textToSpeech(anyString());
        verify(speechWorkerService, never()).generate(any());
        verify(azureTtsService, never()).textToSpeech(anyString());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldMarkFailedWhenFishSpeechErrors() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_FISH_SPEECH);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(fishSpeechService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(fishSpeechService.textToSpeech(anyString()))
                .thenThrow(new RuntimeException("Fish Speech error: 503"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertNotNull(item.getNextAttemptAt());
        assertTrue(item.getAttemptCount() > 0);
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldSkipWhenFishSpeechNotConfigured() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_FISH_SPEECH);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(fishSpeechService.isConfigured()).thenReturn(false);

        service.processQueue();

        verify(repository, never()).findNext(any(Date.class), anyInt(), any());
        verify(fishSpeechService, never()).textToSpeech(anyString());
    }

    @Test
    void processQueue_shouldUseLocalAiKokoroWhenQueueProviderIsLocalAiKokoro() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(anyString(), eq(""))).thenReturn("audio-data".getBytes());

        service.processQueue();

        verify(localAiService, times(2)).textToSpeech(anyString(), eq(""));
        verify(speechWorkerService, never()).generate(any());
        verify(fishSpeechService, never()).textToSpeech(anyString());
        verify(r2StorageService, times(2)).putBytes(anyString(), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldMarkFailedWhenLocalAiErrors() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(anyString(), any()))
                .thenThrow(new RuntimeException("LocalAI TTS error: 503"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertNotNull(item.getNextAttemptAt());
        assertTrue(item.getAttemptCount() > 0);
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldSkipWhenLocalAiNotConfigured() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(false);

        service.processQueue();

        verify(repository, never()).findNext(any(Date.class), anyInt(), any());
        verify(localAiService, never()).textToSpeech(anyString(), any());
    }

    @Test
    void publishAsync_shouldUseTtsProviderNotQueueProvider() {
        ReflectionTestUtils.setField(service, "ttsProvider", TtsPublisherService.PROVIDER_AZURE_TTS);
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_FISH_SPEECH);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(azureTtsService.isConfigured()).thenReturn(true);
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(azureTtsService.textToSpeech(anyString())).thenReturn("audio-data".getBytes());

        service.publishAsync(List.of("cat"));

        verify(azureTtsService, times(2)).textToSpeech(anyString());
        verify(fishSpeechService, never()).textToSpeech(anyString());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "记忆，回忆memory | memory",
            "祝愿，愿望wish | wish",
            "兴趣、爱好hobby | hobby",
            "扫墓sweep the tomb | sweep the tomb"
    })
    void processQueue_shouldSanitizeMixedCjkForLocalAiKokoroAndUseSanitizedR2Keys(String raw, String expectedSanitized) {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();
        item.setContent(raw);

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any())).thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(anyString(), eq(""))).thenReturn("audio-data".getBytes());

        service.processQueue();

        var expectedKey = TtsAudioKeyBuilder.buildAudioKey("v1", expectedSanitized, TtsTextUtil.sha256Hex(expectedSanitized));
        verify(localAiService, times(2)).textToSpeech(eq(expectedSanitized), eq(""));
        verify(r2StorageService, times(2)).putBytes(eq(expectedKey), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldPublishDistinctNormalAndPunctKeysForFullwidthPunctuation() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();
        item.setContent("Hello，world！");

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any())).thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(anyString(), eq(""))).thenReturn("audio-data".getBytes());

        service.processQueue();

        var expectedNormal = "Hello, world!";
        var expectedPunct = "Hello, comma, world, exclamation mark";
        var normalKey = TtsAudioKeyBuilder.buildAudioKey("v1", expectedNormal, TtsTextUtil.sha256Hex(expectedNormal));
        var punctKey = TtsAudioKeyBuilder.buildAudioKey("v1", expectedPunct, TtsTextUtil.sha256Hex(expectedPunct));

        verify(localAiService).textToSpeech(expectedNormal, "");
        verify(localAiService).textToSpeech(expectedPunct, "");
        verify(r2StorageService).putBytes(eq(normalKey), any(byte[].class), eq("audio/mpeg"));
        verify(r2StorageService).putBytes(eq(punctKey), any(byte[].class), eq("audio/mpeg"));
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldSkipSynthesisWhenSanitizedR2KeyAlreadyExists() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();
        item.setId(1L);
        item.setContent("记忆，回忆memory");

        var expectedMemoryKey = TtsAudioKeyBuilder.buildAudioKey("v1", "memory", TtsTextUtil.sha256Hex("memory"));
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any())).thenReturn(List.of(item));
        when(r2StorageService.exists(expectedMemoryKey)).thenReturn(true);

        service.processQueue();

        verify(localAiService, never()).textToSpeech(anyString(), any());
        verify(r2StorageService, never()).putBytes(anyString(), any(byte[].class), anyString());
        verify(repository).deleteById(1L);
    }

    @Test
    void processQueue_shouldFailFastOnNonRetryableTensorErrorAndContinueBatch() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var poisonItem = createItem();
        poisonItem.setId(1L);
        poisonItem.setContent("memory");

        var healthyItem = createItem();
        healthyItem.setId(2L);
        healthyItem.setContent("hello");

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(poisonItem, healthyItem));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(eq("memory"), any()))
                .thenThrow(new RuntimeException("LocalAI TTS error: 500 INTERNAL_SERVER_ERROR body: torch.cat(): expected a non-empty list of Tensors"));
        when(localAiService.textToSpeech(eq("hello"), any()))
                .thenReturn("audio-data".getBytes());

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, poisonItem.getStatus());
        assertEquals(288, poisonItem.getAttemptCount());
        assertNull(poisonItem.getNextAttemptAt());
        verify(repository).save(poisonItem);
        verify(repository, never()).deleteById(1L);
        verify(repository).deleteById(2L);
    }

    @Test
    void processQueue_shouldFailFastOnEmptyPhonemeError() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var item = createItem();

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any())).thenReturn(List.of(item));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(anyString(), any()))
                .thenThrow(new RuntimeException("LocalAI TTS error: 500 body: empty phoneme output"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, item.getStatus());
        assertEquals(288, item.getAttemptCount());
        assertNull(item.getNextAttemptAt());
        verify(repository).save(item);
    }

    @Test
    void processQueue_shouldRetryTransientErrorAndStopBatch() {
        ReflectionTestUtils.setField(service, "queueTtsProvider", TtsPublisherService.PROVIDER_LOCALAI_KOKORO);
        var failingItem = createItem();
        failingItem.setId(1L);
        failingItem.setContent("memory");

        var nextItem = createItem();
        nextItem.setId(2L);
        nextItem.setContent("hello");

        when(r2StorageService.isConfigured()).thenReturn(true);
        when(localAiService.isConfigured()).thenReturn(true);
        when(repository.findNext(any(Date.class), anyInt(), any()))
                .thenReturn(List.of(failingItem, nextItem));
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(localAiService.textToSpeech(eq("memory"), any()))
                .thenThrow(new RuntimeException("LocalAI TTS error: 503"));

        service.processQueue();

        assertEquals(TtsPublishQueue.STATUS_FAILED, failingItem.getStatus());
        assertEquals(1, failingItem.getAttemptCount());
        assertNotNull(failingItem.getNextAttemptAt());
        verify(repository).save(failingItem);
        verify(localAiService, never()).textToSpeech(eq("hello"), any());
        verify(repository, never()).deleteById(2L);
    }

    @Test
    void publishAsync_shouldMarkExhaustedOnNonRetryableError() {
        when(r2StorageService.isConfigured()).thenReturn(true);
        when(r2StorageService.exists(anyString())).thenReturn(false);
        when(speechWorkerService.generate(any()))
                .thenThrow(new RuntimeException("torch.cat(): expected a non-empty list of Tensors"));

        service.publishAsync(List.of("cat"));

        var captor = ArgumentCaptor.forClass(TtsPublishQueue.class);
        verify(repository).save(captor.capture());
        var saved = captor.getValue();
        assertEquals(TtsPublishQueue.STATUS_FAILED, saved.getStatus());
        assertEquals(288, saved.getAttemptCount());
        assertNull(saved.getNextAttemptAt());
    }

    private TtsPublishQueue createItem() {
        var item = new TtsPublishQueue();
        item.setId(1L);
        item.setTtsVersion("v1");
        item.setStatus(TtsPublishQueue.STATUS_PENDING);
        item.setContent("Hello world.");
        item.setCreatedDate(new Date());
        item.setLastUpdatedDate(new Date());
        return item;
    }

    private SpeechWorkerService.GenerateResponse speechWorkerResponse() {
        var response = new SpeechWorkerService.GenerateResponse();
        response.audioBase64 = Base64.getEncoder().encodeToString("hello".getBytes());
        response.mimeType = "audio/mpeg";
        return response;
    }
}
