package com.zjl.collaboration.web;

import com.zjl.collaboration.service.MeetingService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetingControllerBindingTest {
    @Test
    void bindsMeetingQueryAndPathParametersWithoutCompilerParameterNames() throws Exception {
        var service = mock(MeetingService.class);
        when(service.listMine(7L, "demo")).thenReturn(List.of());
        var mvc = MockMvcBuilders.standaloneSetup(new MeetingController(service)).build();

        mvc.perform(get("/api/meetings/my").header("X-User-Id", "7").param("userName", "demo"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/meetings/42").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"demo\",\"room\":\"A\",\"date\":\"2026-12-07\",\"startTime\":\"10:00\",\"endTime\":\"11:00\"}"))
                .andExpect(status().isOk());
        mvc.perform(delete("/api/meetings/42")).andExpect(status().isOk());

        verify(service).listMine(7L, "demo");
        verify(service).update(eq(42L), eq("demo"), eq("A"), eq("2026-12-07"),
                eq("10:00"), eq("11:00"), isNull(), isNull());
        verify(service).delete(42L);
    }
}
