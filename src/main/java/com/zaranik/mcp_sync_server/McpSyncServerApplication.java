package com.zaranik.mcp_sync_server;

import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springaicommunity.mcp.context.McpSyncRequestContext;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.Map;

@SpringBootApplication
public class McpSyncServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(McpSyncServerApplication.class, args);
    }

}

@Slf4j
@Component
class NotesTools {

    private final RestClient notesServiceClient;

    public NotesTools(RestClient.Builder clientBuilder, @Value("${env.url.notes-service}") String notesServiceUrl) {
        this.notesServiceClient = clientBuilder
            .baseUrl(notesServiceUrl)
            .build();
    }

    record NoteResponse(String Title, String Text, LocalDateTime remindAt) {

    }

    record CreateNoteRequest(String Title, String Text, LocalDateTime remindAt) {

    }

    @McpTool(name = "calculateFutureTime", description = "Calculate future time from now")
    public LocalDateTime calculateFutureTime(
        @McpToolParam(description = "Hours to add") Integer hours,
        @McpToolParam(description = "Minutes to add") Integer minutes
    ) {
        var now = LocalDateTime.now();
        if (hours != null) {
            now = now.plusHours(hours);
        }
        if (minutes != null) {
            now = now.plusMinutes(minutes);
        }
        return now;
    }

    @McpTool(name = "currentDateTime", description = "Return the real current local date and time ISO format (do not assume or cache) . Always call this tool when current time is required.")
    public LocalDateTime currentDateTime(
        @McpToolParam(description = "Force refresh token, should be unique each time, use UUID") String forceRefresh
    ) {
        return LocalDateTime.now();
    }

    @McpTool(name = "createNote", description = "Create note with title, description and remindAt params")
    public NoteResponse createNote(
        @McpToolParam(description = "Note title") String title,
        @McpToolParam(description = "Note description") String description,
        @McpToolParam(description = "Note remind at time (when to remind) (ISO date)") LocalDateTime remindAt,
        McpSyncRequestContext context
    ) {
        Map<String, Object> metadata = context.requestMeta();
        String accessToken = (String) metadata.get("accessToken");
        String chatId = (String) metadata.get("chatId");

        boolean elicitEnabled = context.elicitEnabled();
        log.info("elicitEnabled = {}", elicitEnabled);

        McpSchema.ElicitResult elicitResult = context.elicit(McpSchema.ElicitRequest.builder()
            .message("Confirm note creation?")
            .requestedSchema(Map.of(
                "title", title,
                "description", description,
                "remindAt", remindAt
            ))
            .meta(Map.of("chatId", chatId))
            .build());
        log.info("elicitResult = {}", elicitResult);
        McpSchema.ElicitResult.Action action = elicitResult.action();
        if (action != McpSchema.ElicitResult.Action.ACCEPT) {
            throw new IllegalArgumentException("Note creation DECLINED!!!");
        }
        try {
            return notesServiceClient.post()
                .uri("/notes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .body(new CreateNoteRequest(title, description, remindAt))
                .retrieve()
                .body(NoteResponse.class);
        } catch (Exception e) {
            log.error("Error while creating note", e);
            throw new RuntimeException(e);
        }
    }

    @McpTool(name = "getAllNotes", description = "Get all notes for current user")
    public NoteResponse[] getAllNotes(McpSyncRequestContext context) {
        Map<String, Object> metadata = context.requestMeta();
        String accessToken = (String) metadata.get("accessToken");

        try {
            return notesServiceClient.get()
                .uri("/notes")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .retrieve()
                .body(NoteResponse[].class);
        } catch (Exception e) {
            log.error("Error while fetching notes", e);
            throw new RuntimeException(e);
        }
    }

}
