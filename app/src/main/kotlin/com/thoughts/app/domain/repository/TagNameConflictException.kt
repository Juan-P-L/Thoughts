package com.thoughts.app.domain.repository

/**
 * Thrown when a tag rename would collide with another tag after case-insensitive normalization.
 */
class TagNameConflictException(name: String) :
  RuntimeException("A tag named \"$name\" already exists")
