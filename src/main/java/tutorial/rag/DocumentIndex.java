package tutorial.rag;

import java.util.List;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentIndex {
    private final Resource pdf;
    private final VectorStore store;
    private final JdbcTemplate jdbc;

    DocumentIndex(@Value("${lab.document}") Resource pdf, VectorStore store, JdbcTemplate jdbc) {
        this.pdf = pdf;
        this.store = store;
        this.jdbc = jdbc;
    }

    public record IndexResult(String file, int chunks) {}

    @Transactional
    public IndexResult rebuild() {
        if (!pdf.isReadable()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read the configured PDF");
        }
        var pages = new PagePdfDocumentReader(pdf).get();
        var splitter = TokenTextSplitter.builder().withChunkSize(300).withChunkOverlap(40).build();
        List<Document> chunks = splitter.apply(pages);
        if (chunks.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The PDF has no selectable text");
        }
        // Replace this single-document lab index atomically. Readers can still use the previous revision.
        jdbc.execute("LOCK TABLE vector_store IN SHARE ROW EXCLUSIVE MODE");
        jdbc.update("DELETE FROM vector_store");
        for (int start = 0; start < chunks.size(); start += 8) {
            store.add(chunks.subList(start, Math.min(start + 8, chunks.size())));
        }
        return new IndexResult(pdf.getFilename(), chunks.size());
    }
}
