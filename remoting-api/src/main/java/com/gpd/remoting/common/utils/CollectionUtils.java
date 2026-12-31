package com.gpd.remoting.common.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Helpers for sorting lists and translating remoting settings between maps and lists of
 * textual entries.
 */
public class CollectionUtils {

  /**
   * Sorts the supplied list in place using natural order.
   * Elements must be mutually comparable even though the signature accepts any element
   * type.
   * @return the original list, including null when passed through
   */
  @SuppressWarnings({"unchecked", "rawtypes"})
  public static <T> List<T> sort(List<T> list) {
    if (list != null && list.size() > 0) {
      Collections.sort((List) list);
    }
    return list;
  }

  // Compare just the portion after the final dot, ignoring case. Null names sort ahead of
  // any non-null name.
  private static final Comparator<String> SIMPLE_NAME_COMPARATOR = new Comparator<String>() {
    @Override
    public int compare(String s1, String s2) {
      if (s1 == null && s2 == null) {
        return 0;
      }
      if (s1 == null) {
        return -1;
      }
      if (s2 == null) {
        return 1;
      }
      int i1 = s1.lastIndexOf('.');
      if (i1 >= 0) {
        s1 = s1.substring(i1 + 1);
      }
      int i2 = s2.lastIndexOf('.');
      if (i2 >= 0) {
        s2 = s2.substring(i2 + 1);
      }
      return s1.compareToIgnoreCase(s2);
    }
  };

  /**
   * Orders qualified names by their final component so package prefixes do not dominate
   * the sort.
   * @return the same list, updated in place when nonempty
   */
  public static List<String> sortSimpleName(List<String> list) {
    if (list != null && list.size() > 0) {
      Collections.sort(list, SIMPLE_NAME_COMPARATOR);
    }
    return list;
  }

  /**
   * Converts each group of textual entries into a key/value map.
   * @param list named groups of entries
   * @param separator delimiter passed to the per-group split
   * @return a new outer map, or null for null input
   */
  public static Map<String, Map<String, String>> splitAll(Map<String, List<String>> list,
      String separator) {
    if (list == null) {
      return null;
    }
    Map<String, Map<String, String>> result = new HashMap<String, Map<String, String>>();
    for (Map.Entry<String, List<String>> entry : list.entrySet()) {
      result.put(entry.getKey(), split(entry.getValue(), separator));
    }
    return result;
  }

  /**
   * Converts each nested map into a separate list of textual entries.
   * @param map named groups of key/value entries
   * @param separator delimiter placed between keys and nonempty values
   * @return a new outer map, or null for null input
   */
  public static Map<String, List<String>> joinAll(Map<String, Map<String, String>> map,
      String separator) {
    if (map == null) {
      return null;
    }
    Map<String, List<String>> result = new HashMap<String, List<String>>();
    for (Map.Entry<String, Map<String, String>> entry : map.entrySet()) {
      result.put(entry.getKey(), join(entry.getValue(), separator));
    }
    return result;
  }

  /**
   * Reads the first separator occurrence in each entry. A bare key gets an empty value and
   * later duplicates replace earlier ones.
   * @param separator separator to search for. Use a single character to match the one-
   * character advance after a match.
   * @return a new map, or null for a null list
   */
  public static Map<String, String> split(List<String> list, String separator) {
    if (list == null) {
      return null;
    }
    Map<String, String> map = new HashMap<String, String>();
    if (list == null || list.size() == 0) {
      return map;
    }
    for (String item : list) {
      // A delimiter-free entry is retained as a key with an empty value so it can round-
      // trip through the corresponding join operation.
      int index = item.indexOf(separator);
      if (index == -1) {
        map.put(item, "");
      } else {
        map.put(item.substring(0, index), item.substring(index + 1));
      }
    }
    return map;
  }

  /**
   * Renders a map as one string per entry, using the map's iteration order.
   * Null and empty values are represented by the bare key.
   * @return a new list, or null for a null map
   */
  public static List<String> join(Map<String, String> map, String separator) {
    if (map == null) {
      return null;
    }
    List<String> list = new ArrayList<String>();
    if (map == null || map.size() == 0) {
      return list;
    }
    for (Map.Entry<String, String> entry : map.entrySet()) {
      String key = entry.getKey();
      String value = entry.getValue();
      if (value == null || value.length() == 0) {
        list.add(key);
      } else {
        list.add(key + separator + value);
      }
    }
    return list;
  }

  /**
   * Combines list entries into one string. A separator is appended only when text has
   * already been accumulated.
   * @param separator text inserted between accumulated content and the next entry
   */
  public static String join(List<String> list, String separator) {
    StringBuilder sb = new StringBuilder();
    for (String ele : list) {
      if (sb.length() > 0) {
        sb.append(separator);
      }
      sb.append(ele);
    }
    return sb.toString();
  }

  /**
   * Compares map sizes and looks up each left-hand key in the right-hand map.
   * A lookup of an absent key produces null, which compares equal to an explicit null
   * value.
   */
  public static boolean mapEquals(Map<?, ?> map1, Map<?, ?> map2) {
    if (map1 == null && map2 == null) {
      return true;
    }
    if (map1 == null || map2 == null) {
      return false;
    }
    if (map1.size() != map2.size()) {
      return false;
    }
    for (Map.Entry<?, ?> entry : map1.entrySet()) {
      Object key = entry.getKey();
      Object value1 = entry.getValue();
      // Read by key so the comparison works across different iteration orders and map
      // implementations.
      Object value2 = map2.get(key);
      if (!objectEquals(value1, value2)) {
        return false;
      }
    }
    return true;
  }

  private static boolean objectEquals(Object obj1, Object obj2) {
    if (obj1 == null && obj2 == null) {
      return true;
    }
    if (obj1 == null || obj2 == null) {
      return false;
    }
    return obj1.equals(obj2);
  }

  /**
   * Reads a non-null sequence of alternating string keys and values.
   * Repeated keys keep their last value.
   * @throws IllegalArgumentException if there is no value for the final key
   */
  public static Map<String, String> toStringMap(String... pairs) {
    Map<String, String> parameters = new HashMap<String, String>();
    if (pairs.length > 0) {
      if (pairs.length % 2 != 0) {
        throw new IllegalArgumentException("pairs must be even.");
      }
      for (int i = 0; i < pairs.length; i = i + 2) {
        parameters.put(pairs[i], pairs[i + 1]);
      }
    }
    return parameters;
  }

  /**
   * Reads alternating keys and values into a mutable map.
   * The caller is responsible for supplying values consistent with the requested generic
   * types.
   * @return a new empty map when the argument array is null or empty
   * @throws IllegalArgumentException if the input has odd length
   */
  @SuppressWarnings("unchecked")
  public static <K, V> Map<K, V> toMap(Object... pairs) {
    Map<K, V> ret = new HashMap<K, V>();
    if (pairs == null || pairs.length == 0) return ret;

    if (pairs.length % 2 != 0) {
      throw new IllegalArgumentException("Map pairs can not be odd number.");
    }
    int len = pairs.length / 2;
    for (int i = 0; i < len; i++) {
      ret.put((K) pairs[2 * i], (V) pairs[2 * i + 1]);
    }
    return ret;
  }

  public static boolean isEmpty(Collection<?> collection) {
    return collection == null || collection.size() == 0;
  }

  public static boolean isNotEmpty(Collection<?> collection) {
    return collection != null && collection.size() > 0;
  }

  private CollectionUtils() {}

}
