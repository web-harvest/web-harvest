/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

    Redistribution and use of this software in source and binary forms,
    with or without modification, are permitted provided that the following
    conditions are met:

    * Redistributions of source code must retain the above
      copyright notice, this list of conditions and the
      following disclaimer.

    * Redistributions in binary form must reproduce the above
      copyright notice, this list of conditions and the
      following disclaimer in the documentation and/or other
      materials provided with the distribution.

    * The name of Web-Harvest may not be used to endorse or promote
      products derived from this software without specific prior
      written permission.

    THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
    AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
    IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
    ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
    LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
    CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
    SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
    INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
    CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
    ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
    POSSIBILITY OF SUCH DAMAGE.

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.runtime.variables;

import org.apache.commons.collections.iterators.EmptyIterator;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * Canonical variable representing an empty value.
 *
 * <p>String and binary conversions return empty values, collection and iterator
 * conversions are empty, and {@link #isEmpty()} always returns true.</p>
 */
public class EmptyVariable extends Variable {

    /** Shared singleton instance representing an empty variable value. */
    public static final EmptyVariable INSTANCE = new EmptyVariable();
    private static final byte[] EMPTY_BYTE_ARRAY = new byte[0];

    private EmptyVariable() {
    }

    /**
     * Returns the empty string representation of this variable.
     *
     * @return an empty string
     */
    @Override
    public String toString() {
        return StringUtils.EMPTY;
    }

    /**
     * Returns the empty string representation; the charset is not needed for an empty value.
     *
     * @param charset character set name accepted by the variable conversion API
     * @return an empty string
     */
    @Override
    public String toString(String charset) {
        return StringUtils.EMPTY;
    }

    /**
     * Returns the shared zero-length byte array.
     *
     * @return an empty byte array
     */
    @Override
    public byte[] toBinary() {
        return EMPTY_BYTE_ARRAY;
    }

    /**
     * Returns the shared zero-length byte array; the charset does not affect an empty value.
     *
     * @param charset character set name accepted by the variable conversion API
     * @return an empty byte array
     */
    @Override
    public byte[] toBinary(String charset) {
        return EMPTY_BYTE_ARRAY;
    }

    /**
     * Returns an immutable empty list of variables.
     *
     * @return an empty list
     */
    @Override
    public List<Variable> toList() {
        return Collections.emptyList();
    }

    /**
     * Indicates that this variable contains no value.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isEmpty() {
        return true;
    }

    /**
     * Returns the empty string as the wrapped representation of this variable.
     *
     * @return an empty string
     */
    @Override
    public Object getWrappedObject() {
        return StringUtils.EMPTY;
    }

    /**
     * Returns the shared empty iterator.
     *
     * @return an iterator with no elements
     */
    @Override
    public Iterator toIterator() {
        return EmptyIterator.INSTANCE;
    }

}