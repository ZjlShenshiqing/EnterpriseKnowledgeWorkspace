package com.zjl.knowledge.service.reliable;

import com.zjl.knowledge.mapper.ReliableTaskMapper;
import org.junit.jupiter.api.Test;
import com.zjl.knowledge.entity.ReliableTaskLease;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableTaskServiceTest {
    @Test
    void enqueueReturnsExistingTaskForSameTypeAndIdempotencyKey() {
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        when(mapper.findId("OBJECT_DELETE_TASK", "document:10:object")).thenReturn(42L);
        ReliableTaskService service = new ReliableTaskService(mapper);
        assertEquals(42L, service.enqueue("OBJECT_DELETE_TASK", 10L, "document:10:object", "{}", 3));
        verify(mapper).enqueue(anyLong(), eq("OBJECT_DELETE_TASK"), eq(10L),
                eq("document:10:object"), eq("{}"), eq(3));
    }

    @Test
    void claimReturnsLeaseOnlyForWinningWorker() {
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        when(mapper.claim(eq(10L), eq("worker"), anyString())).thenReturn(1, 0);
        ReliableTaskService service = new ReliableTaskService(mapper);
        String token = service.claim(10L, "worker");
        assertNotNull(token);
        assertNull(service.claim(10L, "worker"));
        verify(mapper).claim(10L, "worker", token);
    }

    @Test
    void oldLeaseCannotCompleteOrRefreshNewOwnersTask() {
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        ReliableTaskService service = new ReliableTaskService(mapper);
        when(mapper.complete(10L, "old")).thenReturn(0);
        when(mapper.heartbeat(10L, "old")).thenReturn(0);
        assertFalse(service.complete(10L, "old"));
        assertFalse(service.heartbeat(10L, "old"));
        assertFalse(service.fail(10L, "old", "ERROR", "failed", 10));
    }

    @Test
    void rejectsEmptyLeaseIdentity() {
        ReliableTaskService service = new ReliableTaskService(mock(ReliableTaskMapper.class));
        assertThrows(IllegalArgumentException.class, () -> service.claim(10L, " "));
        assertThrows(IllegalArgumentException.class, () -> service.complete(10L, ""));
    }

    @Test
    void timeoutRecoveryRequiresObservedLeaseAndPositiveTimeout() {
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        ReliableTaskService service = new ReliableTaskService(mapper);
        when(mapper.recoverTimedOut(10L, "old", 600, 30)).thenReturn(1, 0);
        assertTrue(service.recoverTimedOut(10L, "old", 600, 30));
        assertFalse(service.recoverTimedOut(10L, "old", 600, 30));
        assertThrows(IllegalArgumentException.class, () -> service.recoverTimedOut(10L, "old", 0, 30));
    }

    @Test
    void recoverExpiredCountsOnlyLeasesStillOwnedAndExpired() {
        ReliableTaskMapper mapper = mock(ReliableTaskMapper.class);
        ReliableTaskService service = new ReliableTaskService(mapper);
        ReliableTaskLease first = new ReliableTaskLease();
        first.setId(10L);
        first.setLockToken("first");
        ReliableTaskLease second = new ReliableTaskLease();
        second.setId(20L);
        second.setLockToken("second");
        when(mapper.findExpired(600, 10)).thenReturn(List.of(first, second));
        when(mapper.recoverTimedOut(10L, "first", 600, 30)).thenReturn(1);
        when(mapper.recoverTimedOut(20L, "second", 600, 30)).thenReturn(0);
        assertEquals(1, service.recoverExpired(600, 30, 10));
    }
}
