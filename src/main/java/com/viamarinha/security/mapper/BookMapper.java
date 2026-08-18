package com.viamarinha.security.mapper;

import com.viamarinha.security.dto.BookRequest;
import com.viamarinha.security.dto.BookResponse;
import com.viamarinha.security.entity.Book;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface BookMapper {

    @Mapping(target = "id", ignore = true)
    Book toEntity(BookRequest request);

    BookResponse toResponse(Book book);
}
