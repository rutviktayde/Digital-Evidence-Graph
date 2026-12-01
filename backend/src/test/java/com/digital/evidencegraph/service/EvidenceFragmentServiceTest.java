package com.digital.evidencegraph.service;

import com.digital.evidencegraph.model.EvidenceFragment;
import com.digital.evidencegraph.repository.Repositories.EvidenceFragmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.lang.reflect.Proxy;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceFragmentServiceTest {

    private EvidenceFragmentRepository repo;
    private EvidenceFragmentService service;

    private Optional<EvidenceFragment> existingToReturn;
    private boolean throwDuplicateKeyOnSave;
    private final AtomicInteger saveCalls = new AtomicInteger();
    private final AtomicInteger findCalls = new AtomicInteger();
    private final AtomicReference<Object[]> lastFindArgs = new AtomicReference<>();

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        existingToReturn = Optional.empty();
        throwDuplicateKeyOnSave = false;
        saveCalls.set(0);
        findCalls.set(0);
        lastFindArgs.set(null);

        repo = (EvidenceFragmentRepository) Proxy.newProxyInstance(
                EvidenceFragmentRepository.class.getClassLoader(),
                new Class<?>[]{EvidenceFragmentRepository.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd".equals(name)) {
                        findCalls.incrementAndGet();
                        lastFindArgs.set(args);
                        return existingToReturn;
                    }
                    if ("save".equals(name) && args.length == 1) {
                        saveCalls.incrementAndGet();
                        if (throwDuplicateKeyOnSave) {
                            throw new DuplicateKeyException("Simulated duplicate key");
                        }
                        EvidenceFragment f = (EvidenceFragment) args[0];
                        if (f.getId() == null) {
                            f.setId("frag-saved-1");
                        }
                        return f;
                    }
                    return null;
                }
        );
        service = new EvidenceFragmentService(repo);
    }

    @Test
    void createOrGetFragment_validOffsetsAndText_createsFragment() {
        EvidenceFragment fragment = service.createOrGetFragment("proj-1", "run-1", "doc-1", "chunk-1", 5, 15, "valid text", "loc", "sha");
        assertNotNull(fragment);
        assertEquals(5, fragment.getCharStart());
        assertEquals(15, fragment.getCharEnd());
        assertEquals("valid text", fragment.getText());
        assertEquals(1, saveCalls.get());
        assertEquals(1, findCalls.get());

        Object[] findArgs = lastFindArgs.get();
        assertNotNull(findArgs);
        assertEquals("proj-1", findArgs[0]);
        assertEquals("run-1", findArgs[1]);
        assertEquals("doc-1", findArgs[2]);
        assertEquals("chunk-1", findArgs[3]);
        assertEquals(5, findArgs[4]);
        assertEquals(15, findArgs[5]);
    }

    @Test
    void createOrGetFragment_duplicate_returnsExistingWithoutSaving() {
        EvidenceFragment existing = EvidenceFragment.builder()
                .id("fid-existing")
                .projectId("proj-1")
                .runId("run-1")
                .documentId("doc-1")
                .chunkId("chunk-1")
                .charStart(0)
                .charEnd(10)
                .text("source text")
                .build();
        existingToReturn = Optional.of(existing);

        EvidenceFragment result = service.createOrGetFragment("proj-1", "run-1", "doc-1", "chunk-1", 0, 10, "source text", "", "");
        assertSame(existing, result);
        assertEquals(0, saveCalls.get(), "Duplicate must not trigger a save");
        assertEquals(1, findCalls.get());
    }

    @Test
    void createOrGetFragment_invalidOffsets_returnsNullWithoutSaving() {
        EvidenceFragment result = service.createOrGetFragment("proj", "run", "doc", "chunk", -1, 5, "text", "", "");
        assertNull(result);

        result = service.createOrGetFragment("proj", "run", "doc", "chunk", 5, 5, "text", "", "");
        assertNull(result);

        result = service.createOrGetFragment("proj", "run", "doc", "chunk", 10, 5, "text", "", "");
        assertNull(result);

        assertEquals(0, saveCalls.get(), "Invalid offsets must never trigger save");
        assertEquals(0, findCalls.get(), "Invalid offsets must never trigger repository lookup");
    }

    @Test
    void createOrGetFragment_nullText_returnsNullWithoutSaving() {
        EvidenceFragment result = service.createOrGetFragment("proj", "run", "doc", "chunk", 0, 10, null, "", "");
        assertNull(result);
        assertEquals(0, saveCalls.get(), "Null text must not trigger save");
        assertEquals(0, findCalls.get(), "Null text must not trigger lookup");
    }

    @Test
    void createOrGetFragment_blankText_returnsNullWithoutSaving() {
        EvidenceFragment resultBlank = service.createOrGetFragment("proj", "run", "doc", "chunk", 0, 10, "   ", "", "");
        assertNull(resultBlank);

        EvidenceFragment resultEmpty = service.createOrGetFragment("proj", "run", "doc", "chunk", 0, 10, "", "", "");
        assertNull(resultEmpty);

        assertEquals(0, saveCalls.get(), "Blank text must not trigger save");
        assertEquals(0, findCalls.get(), "Blank text must not trigger lookup");
    }

    @Test
    void createOrGetFragment_duplicateKeyRaceCondition_reFetchesExisting() {
        throwDuplicateKeyOnSave = true;
        EvidenceFragment existing = EvidenceFragment.builder().id("fid-race").build();

        // First find call returns empty, second find call (after DuplicateKeyException) returns existing
        final AtomicBoolean firstFind = new AtomicBoolean(true);
        repo = (EvidenceFragmentRepository) Proxy.newProxyInstance(
                EvidenceFragmentRepository.class.getClassLoader(),
                new Class<?>[]{EvidenceFragmentRepository.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("findByProjectIdAndRunIdAndDocumentIdAndChunkIdAndCharStartAndCharEnd".equals(name)) {
                        findCalls.incrementAndGet();
                        if (firstFind.compareAndSet(true, false)) {
                            return Optional.empty();
                        } else {
                            return Optional.of(existing);
                        }
                    }
                    if ("save".equals(name)) {
                        saveCalls.incrementAndGet();
                        throw new DuplicateKeyException("Simulated race condition");
                    }
                    return null;
                }
        );
        service = new EvidenceFragmentService(repo);

        EvidenceFragment result = service.createOrGetFragment("proj", "run", "doc", "chunk", 1, 2, "verified text", "", "");
        assertNotNull(result);
        assertEquals("fid-race", result.getId());
        assertEquals(1, saveCalls.get());
        assertEquals(2, findCalls.get());
    }
}
