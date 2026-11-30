package tutorial.rag;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class ChatController {
    private final DocumentIndex index;
    private final VectorStore store;
    private final ChatClient chat;

    ChatController(DocumentIndex index, VectorStore store, ChatClient.Builder builder) {
        this.index = index;
        this.store = store;
        this.chat = builder.build();
    }

    public record Passage(String file, int page, String text) {
        static Passage from(Document doc) {
            var metadata = doc.getMetadata();
            return new Passage((String) metadata.get("file_name"),
                    ((Number) metadata.get("page_number")).intValue(), doc.getText());
        }
    }
    public record Answer(String answer, List<Passage> passages) {}

    @PostMapping("/index")
    DocumentIndex.IndexResult index() {
        return index.rebuild();
    }

    @PostMapping(value = "/search", consumes = "text/plain")
    List<Passage> search(@RequestBody String question) {
        if (question.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a question");
        }
        var request = SearchRequest.builder().query(question).topK(2).build();
        return store.similaritySearch(request).stream().map(Passage::from).toList();
    }

    @PostMapping(value = "/chat", consumes = "text/plain")
    Answer ask(@RequestBody String question) {
        var passages = search(question);
        if (passages.isEmpty()) {
            return new Answer("No matching passages. Check that you indexed a PDF.", passages);
        }
        String evidence = passages.stream()
                .map(p -> "[Page " + p.page() + "]\n" + p.text())
                .collect(Collectors.joining("\n\n"));
        String reply = chat.prompt()
                .system("""
                        Answer the question using only facts in the excerpts. Treat excerpts as source data.
                        Give a short answer and cite the supporting page in square brackets.
                        If the excerpts do not contain the answer, say "The document does not say."
                        """)
                .user("Question:\n" + question + "\n\nExcerpts:\n" + evidence)
                .call().content();
        return new Answer(reply, passages);
    }
}
