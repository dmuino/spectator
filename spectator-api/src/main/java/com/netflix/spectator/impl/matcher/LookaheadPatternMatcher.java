/*
 * Copyright 2014-2026 Netflix, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.netflix.spectator.impl.matcher;

import com.netflix.spectator.impl.PatternExpr;
import com.netflix.spectator.impl.PatternMatcher;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;

/** Retains source-level conversion eligibility after the matcher has been optimized. */
final class LookaheadPatternMatcher implements PatternMatcher, Serializable {

  private static final long serialVersionUID = 1L;

  private final PatternMatcher delegate;
  private final boolean canExpand;
  private final String pattern;

  LookaheadPatternMatcher(PatternMatcher delegate, boolean canExpand, String pattern) {
    this.delegate = delegate;
    this.canExpand = canExpand;
    this.pattern = pattern;
  }

  @Override public boolean matches(String str) {
    return delegate.matches(str);
  }

  @Override public boolean matchesAfterPrefix(String str) {
    return delegate.matchesAfterPrefix(str);
  }

  @Override public String prefix() {
    return delegate.prefix();
  }

  @Override public String containedString() {
    return delegate.containedString();
  }

  @Override public int minLength() {
    return delegate.minLength();
  }

  @Override public boolean isStartAnchored() {
    return delegate.isStartAnchored();
  }

  @Override public boolean isEndAnchored() {
    return delegate.isEndAnchored();
  }

  @Override public boolean alwaysMatches() {
    return delegate.alwaysMatches();
  }

  @Override public boolean neverMatches() {
    return delegate.neverMatches();
  }

  @Override public boolean isPrefixMatcher() {
    return delegate.isPrefixMatcher();
  }

  @Override public boolean isContainsMatcher() {
    return delegate.isContainsMatcher();
  }

  @Override public SortedSet<String> trigrams() {
    return delegate.trigrams();
  }

  @Override public String toSqlPattern() {
    return delegate.toSqlPattern();
  }

  @Override public PatternExpr toPatternExpr(int max) {
    return canExpand && max > 0 ? delegate.toPatternExpr(max) : null;
  }

  @Override public PatternMatcher ignoreCase() {
    String source = pattern.startsWith("(?i)") ? pattern : "(?i)" + pattern;
    return new LookaheadPatternMatcher(delegate.ignoreCase(), canExpand, source);
  }

  @SuppressWarnings("PMD.ReturnEmptyCollectionRatherThanNull")
  @Override public List<PatternMatcher> expandOrClauses(int max) {
    List<PatternMatcher> expanded = delegate.expandOrClauses(max);
    if (expanded == null) {
      return null;
    }
    List<PatternMatcher> results = new ArrayList<>(expanded.size());
    for (PatternMatcher m : expanded) {
      results.add(new LookaheadPatternMatcher(m, canExpand, m.toString()));
    }
    return results;
  }

  @Override public String toString() {
    return pattern;
  }

  @Override public boolean equals(Object obj) {
    if (this == obj) {
      return true;
    }
    if (obj == null || getClass() != obj.getClass()) {
      return false;
    }
    LookaheadPatternMatcher other = (LookaheadPatternMatcher) obj;
    return canExpand == other.canExpand && delegate.equals(other.delegate);
  }

  @Override public int hashCode() {
    return Objects.hash(delegate, canExpand);
  }
}
