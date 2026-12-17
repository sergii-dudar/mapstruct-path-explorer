package com.dsm.mapstruct.core.util;

import com.dsm.mapstruct.core.util.CollectionTypeResolverUtil;
import lombok.experimental.UtilityClass;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.WildcardType;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.BaseStream;

/**
 * Resolves generic type parameters from collection types.
 */
@UtilityClass
public class CollectionTypeResolverUtil {

    /**
     * Synthetic path segment for the key type of a map, spelled as MapStruct prints it in
     * diagnostics ({@code words{:key}}). It is not a property and is never offered as a completion.
     */
    public static final String MAP_KEY_SEGMENT = "{:key}";

    /**
     * Synthetic path segment for the value type of a map, spelled as MapStruct prints it in
     * diagnostics ({@code words{:value}}). It is not a property and is never offered as a completion.
     */
    public static final String MAP_VALUE_SEGMENT = "{:value}";

    /**
     * Checks if a class holds elements typed by its first type argument.
     * Covers everything MapStruct forges an element mapping for: arrays, every {@link Iterable}
     * (lists, sets, queues, plain collections) and streams.
     */
    public static boolean isElementContainer(Class<?> clazz) {
        return clazz.isArray() ||
               Iterable.class.isAssignableFrom(clazz) ||
               BaseStream.class.isAssignableFrom(clazz);
    }

    /**
     * Checks if a path segment is one of the synthetic map key/value segments.
     */
    public static boolean isMapEntrySegment(String segmentName) {
        return MAP_KEY_SEGMENT.equals(segmentName) || MAP_VALUE_SEGMENT.equals(segmentName);
    }

    /**
     * Checks if a class is a map type.
     */
    public static boolean isMap(Class<?> clazz) {
        return Map.class.isAssignableFrom(clazz);
    }

    /**
     * Resolves the key or value type of a map field.
     * For Map<String, Person> and {@link #MAP_VALUE_SEGMENT}, returns Person.class
     * For raw maps, returns Object.class
     *
     * @return the entry type, or null when the field cannot be found
     */
    public static Class<?> resolveMapEntryType(Class<?> ownerClass, String fieldName, String segmentName) {
        try {
            Field field = findField(ownerClass, fieldName);
            if (field != null) {
                int index = MAP_KEY_SEGMENT.equals(segmentName) ? 0 : 1;
                Class<?> entryType = resolveTypeArgument(field.getGenericType(), index);
                return entryType != null ? entryType : Object.class;
            }
        } catch (Exception e) {
            // Ignore and return null
        }
        return null;
    }

    /**
     * Resolves one type argument of a generic type to a class.
     * Handles plain classes (List<Person>), nested generics (List<Set<Person>> yields Set) and
     * bounded wildcards (List<? extends Person> yields Person).
     *
     * @return the argument class, or null for raw types and unresolvable arguments
     */
    private static Class<?> resolveTypeArgument(Type genericType, int index) {
        if (!(genericType instanceof ParameterizedType parameterizedType)) {
            return null;
        }

        Type[] typeArgs = parameterizedType.getActualTypeArguments();
        if (index >= typeArgs.length) {
            return null;
        }

        Type typeArg = typeArgs[index];
        if (typeArg instanceof WildcardType wildcardType && wildcardType.getUpperBounds().length > 0) {
            typeArg = wildcardType.getUpperBounds()[0];
        }
        if (typeArg instanceof Class<?> argumentClass) {
            return argumentClass;
        }
        if (typeArg instanceof ParameterizedType nested && nested.getRawType() instanceof Class<?> rawClass) {
            return rawClass;
        }
        return null;
    }

    /**
     * Checks if a class is a collection type.
     */
    public static boolean isCollection(Class<?> clazz) {
        return clazz.isArray() ||
               Collection.class.isAssignableFrom(clazz) ||
               List.class.isAssignableFrom(clazz) ||
               Set.class.isAssignableFrom(clazz);
    }

    /**
     * Resolves the item type of a collection field.
     * For List<Person>, returns Person.class
     * For arrays, returns component type
     * For raw types, returns Object.class
     */
    public static Class<?> resolveCollectionItemType(Class<?> ownerClass, String fieldName) {
        try {
            // Try to find the field
            Field field = findField(ownerClass, fieldName);
            if (field != null) {
                return resolveCollectionItemType(field.getGenericType(), field.getType());
            }
        } catch (Exception e) {
            // Ignore and return null
        }
        return null;
    }

    /**
     * Resolves the item type of a collection from a method return type.
     */
    public Class<?> resolveCollectionItemTypeFromMethod(Method method) {
        return resolveCollectionItemType(method.getGenericReturnType(), method.getReturnType());
    }

    /**
     * Resolves the item type of a collection from a generic type.
     */
    private static Class<?> resolveCollectionItemType(Type genericType, Class<?> rawType) {
        // Handle arrays
        if (rawType.isArray()) {
            return rawType.getComponentType();
        }

        // Handle parameterized types (List<Person>, Set<String>, etc.)
        Class<?> itemType = resolveTypeArgument(genericType, 0);
        if (itemType != null) {
            return itemType;
        }

        // For raw types or unknown, return Object
        return Object.class;
    }

    /**
     * Checks if a method is a collection accessor method.
     * Note: These methods are available on List/Deque interfaces in Java 21+.
     * Arrays do NOT have these methods - they should be accessed via array indexing in MapStruct.
     *
     * Supported methods:
     * - getFirst() - List/Deque method (Java 21+)
     * - getLast() - List/Deque method (Java 21+)
     * - get(int) - List method
     * - first() - Some collection libraries
     * - last() - Some collection libraries
     */
    public static boolean isCollectionAccessor(String methodName) {
        return methodName.equals("getFirst") ||
               methodName.equals("getLast") ||
               methodName.equals("get") ||
               methodName.equals("first") ||
               methodName.equals("last");
    }

    /**
     * Checks if a property name is a MapStruct collection accessor property.
     * MapStruct uses property-style syntax for collection accessors:
     * - orders.first (not orders.getFirst())
     * - orders.last (not orders.getLast())
     * - items.empty (checks if empty)
     *
     * These are the property names that MapStruct recognizes for collections.
     */
    public static boolean isMapStructCollectionProperty(String propertyName) {
        return propertyName.equals("first") ||
               propertyName.equals("last") ||
               propertyName.equals("empty");
    }

    /**
     * Checks if a specific class type supports collection accessor methods.
     * Arrays do NOT support getFirst()/getLast() - only List and Deque interfaces do.
     */
    public static boolean supportsCollectionAccessors(Class<?> clazz) {
        // Arrays don't have getFirst/getLast methods
        if (clazz.isArray()) {
            return false;
        }
        // List and its implementations support these methods
        return List.class.isAssignableFrom(clazz);
    }

    /**
     * For collection accessor methods, resolves the return type considering generics.
     * For example, if we call getFirst() on List<Person>, returns Person.class
     */
    public static Class<?> resolveCollectionAccessorReturnType(Class<?> collectionType, String methodName, Field sourceField) {
        if (!isCollectionAccessor(methodName)) {
            return null;
        }

        // If we have the source field, extract generic type
        if (sourceField != null) {
            return resolveCollectionItemType(sourceField.getGenericType(), sourceField.getType());
        }

        // Otherwise, try to infer from collection type itself
        return Object.class;
    }

    /**
     * Finds a field in a class hierarchy.
     */
    private static Field findField(Class<?> clazz, String fieldName) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        return null;
    }
}
