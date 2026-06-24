package com.intuit.fuzzymatcher.component;

import com.intuit.fuzzymatcher.domain.Element;
import com.intuit.fuzzymatcher.domain.ElementClassification;
import com.intuit.fuzzymatcher.domain.ElementType;
import com.intuit.fuzzymatcher.domain.MatchType;
import com.intuit.fuzzymatcher.domain.Token;
import com.intuit.fuzzymatcher.exception.MatchException;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class TokenRepo {

    private static final double AGE_RANGE_BASE = 10D;
    private static final double FIVE_YEARS_IN_MILLIS = 15777e7D;
    private static final Map<ElementType, Double> RANGE_BASE_OVERRIDES = createRangeBaseOverrides();

    private Map<ElementClassification, Repo> repoMap;

    public TokenRepo() {
        this.repoMap = new ConcurrentHashMap<>();
    }

    private static Map<ElementType, Double> createRangeBaseOverrides() {
        Map<ElementType, Double> rangeBaseOverrides = new EnumMap<>(ElementType.class);
        rangeBaseOverrides.put(ElementType.AGE, AGE_RANGE_BASE);
        rangeBaseOverrides.put(ElementType.DATE, FIVE_YEARS_IN_MILLIS);
        return rangeBaseOverrides;
    }

    public void put(Token token) {

        ElementClassification elementClassification = token.getElement().getElementClassification();
        Repo repo = repoMap.get(elementClassification);

        if (repo == null) {
            repo = new Repo(token.getElement().getMatchType());
            repoMap.put(elementClassification, repo);
        }
        repo.put(token, token.getElement());
    }

    public Set<Element> get(Token token) {
        Repo repo = repoMap.get(token.getElement().getElementClassification());
        if (repo != null) {
            return repo.get(token);
        }
        return Collections.emptySet();
    }

    private class Repo {

        MatchType matchType;

        Map<Object, Set<Element>> tokenElementSet;

        TreeSet<Object> tokenBinaryTree;

        Repo(MatchType matchType) {
            this.matchType = matchType;
            tokenElementSet = new ConcurrentHashMap<>();
            if (matchType == MatchType.NEAREST_NEIGHBORS) {
                tokenBinaryTree = new TreeSet<>();
            }
        }

        void put(Token token, Element element) {
            if (matchType == MatchType.NEAREST_NEIGHBORS) {
                tokenBinaryTree.add(token.getValue());
            }
            tokenElementSet.computeIfAbsent(token.getValue(), key -> new HashSet<>())
                    .add(element);
        }

        Set<Element> get(Token token) {
            if (matchType == MatchType.EQUALITY) {
                return getEqualityMatches(token);
            }
            if (matchType == MatchType.NEAREST_NEIGHBORS) {
                return getNearestNeighborMatches(token);
            }
            return Collections.emptySet();
        }

        private Set<Element> getEqualityMatches(Token token) {
            return tokenElementSet.getOrDefault(token.getValue(), Collections.emptySet());
        }

        private Set<Element> getNearestNeighborMatches(Token token) {
            TokenRange tokenRange = createTokenRange(token);
            return tokenBinaryTree.subSet(tokenRange.lower, true, tokenRange.higher, true)
                    .stream()
                    .flatMap(val -> tokenElementSet.get(val).stream()).collect(Collectors.toSet());
        }

        private TokenRange createTokenRange(Token token) {
            ElementType elementType = token.getElement().getElementClassification().getElementType();
            return new TokenRange(token, token.getElement().getNeighborhoodRange(), RANGE_BASE_OVERRIDES.get(elementType));
        }
    }

    private class TokenRange {

        private final Object lower;
        private final Object higher;

        TokenRange(Token token, double neighborhoodRange, Double rangeBaseOverride) {
            Object value = token.getValue();
            if (value instanceof Number) {
                this.lower = getTypedLowerBound((Number) value, neighborhoodRange, rangeBaseOverride);
                this.higher = getTypedHigherBound((Number) value, neighborhoodRange, rangeBaseOverride);
            } else if (value instanceof Date) {
                this.lower = getDateLowerBound((Date) value, neighborhoodRange, rangeBaseOverride);
                this.higher = getDateHigherBound((Date) value, neighborhoodRange, rangeBaseOverride);
            } else {
                throw new MatchException("Data Type not supported");
            }
        }

        TokenRange(Token token, double neighborhoodRange) {
            this(token, neighborhoodRange, null);
        }

        private Object getTypedLowerBound(Number number, double neighborhoodRange, Double rangeBaseOverride) {
            return toOriginalNumberType(number, getLower(number, neighborhoodRange, rangeBaseOverride));
        }

        private Object getTypedHigherBound(Number number, double neighborhoodRange, Double rangeBaseOverride) {
            return toOriginalNumberType(number, getHigher(number, neighborhoodRange, rangeBaseOverride));
        }

        private Object toOriginalNumberType(Number originalNumber, Number rangeBound) {
            if (originalNumber instanceof Double) {
                return rangeBound.doubleValue();
            } else if (originalNumber instanceof Integer) {
                return rangeBound.intValue();
            } else if (originalNumber instanceof Long) {
                return rangeBound.longValue();
            } else if (originalNumber instanceof Float) {
                return rangeBound.floatValue();
            }
            throw new MatchException("Data Type not supported");
        }

        private Date getDateLowerBound(Date date, double neighborhoodRange, Double rangeBaseOverride) {
            return new Date(getLower(date.getTime(), neighborhoodRange, rangeBaseOverride).longValue());
        }

        private Date getDateHigherBound(Date date, double neighborhoodRange, Double rangeBaseOverride) {
            return new Date(getHigher(date.getTime(), neighborhoodRange, rangeBaseOverride).longValue());
        }

        private Number getLower(Number number, double neighborhoodRange, Double rangeBaseOverride) {
            double numericValue = number.doubleValue();
            return numericValue - getRangeOffset(numericValue, neighborhoodRange, rangeBaseOverride);
        }

        private Number getHigher(Number number, double neighborhoodRange, Double rangeBaseOverride) {
            double numericValue = number.doubleValue();
            return numericValue + getRangeOffset(numericValue, neighborhoodRange, rangeBaseOverride);
        }

        private double getRangeOffset(double numericValue, double neighborhoodRange, Double rangeBaseOverride) {
            double rangeBase = rangeBaseOverride != null ? rangeBaseOverride : numericValue;
            return Math.abs(rangeBase * (1.0 - neighborhoodRange));
        }

    }

}
