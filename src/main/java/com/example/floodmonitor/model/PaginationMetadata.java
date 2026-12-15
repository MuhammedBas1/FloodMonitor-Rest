package com.example.floodmonitor.model;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@JacksonXmlRootElement(localName = "pagination")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class PaginationMetadata {
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private String sort;
    private boolean hasNext;
    private boolean hasPrevious;
    private boolean first;
    private boolean last;

    public static PaginationMetadata of(int page, int size, long totalElements, String sort) {
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / size);
        boolean hasPrevious = page > 0 && totalPages > 0;
        boolean hasNext = (page + 1) < totalPages;
        boolean first = page == 0;
        boolean last = totalPages == 0 || (page + 1) >= totalPages;
        return new PaginationMetadata(page, size, totalElements, totalPages, sort, hasNext, hasPrevious, first, last);
    }
}
