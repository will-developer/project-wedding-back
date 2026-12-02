package br.com.wedding.api.gift.category;

import java.util.List;
import java.util.UUID;

import br.com.wedding.api.gift.category.dto.GiftCategoryRequest;
import br.com.wedding.api.gift.category.dto.GiftCategoryResponse;
import br.com.wedding.api.gift.category.dto.GiftCategoryDeletionResponse;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/events/{eventId}/gift-categories")
public class GiftCategoryController {
    private final GiftCategoryService categories;

    public GiftCategoryController(GiftCategoryService categories) { this.categories = categories; }

    @GetMapping
    public ResponseEntity<List<GiftCategoryResponse>> list(@PathVariable UUID eventId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(categories.list(eventId));
    }

    @PostMapping
    public ResponseEntity<GiftCategoryResponse> create(@PathVariable UUID eventId,
            @Valid @RequestBody GiftCategoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(categories.create(eventId, request));
    }

    @DeleteMapping("/{categoryId}")
    public ResponseEntity<Void> delete(@PathVariable UUID eventId, @PathVariable UUID categoryId,
            @RequestParam(defaultValue = "0") @Min(0) long expectedGiftCount) {
        categories.delete(eventId, categoryId, expectedGiftCount);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{categoryId}/deletion-preview")
    public ResponseEntity<GiftCategoryDeletionResponse> deletionPreview(@PathVariable UUID eventId, @PathVariable UUID categoryId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(categories.deletionPreview(eventId, categoryId));
    }

    @PutMapping("/{categoryId}")
    public ResponseEntity<GiftCategoryResponse> update(@PathVariable UUID eventId, @PathVariable UUID categoryId,
            @Valid @RequestBody GiftCategoryRequest request) {
        return ResponseEntity.ok(categories.update(eventId, categoryId, request));
    }
}
