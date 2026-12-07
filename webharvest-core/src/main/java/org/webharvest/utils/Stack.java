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
package org.webharvest.utils;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

/**
 * A simple last-in-first-out stack backed by a linked list.
 *
 * <p>Elements are pushed and popped at the top of the stack. The stack accepts
 * {@code null} elements. The list returned by {@link #getList()} is the live
 * backing list, ordered from the bottom of the stack to the top.</p>
 *
 * @param <T> type of elements stored in the stack
 */
public class Stack<T> {

    /**
     * Shared immutable empty stack.
     *
     * <p>{@link #push(Object)} throws {@link UnsupportedOperationException} on
     * this instance, and {@link #getList()} returns an immutable empty list.
     * Other operations retain their normal empty-stack behavior.</p>
     */
    public static final Stack EMPTY = new Stack() {
        @Override
        public void push(Object o) {
            throw new UnsupportedOperationException("EMPTY stack is immutable.");
        }

        @Override
        public List getList() {
            return Collections.EMPTY_LIST;
        }
    };

    private LinkedList<T> list = new LinkedList<T>();

    /**
     * Pushes an element onto the top of this stack.
     *
     * @param o element to add; {@code null} is permitted
     * @throws UnsupportedOperationException if this is {@link #EMPTY}
     */
    public void push(T o) {
        list.addLast(o);
    }

    /**
     * Removes and returns the element at the top of this stack.
     *
     * @return the removed top element, which may be {@code null}
     * @throws java.util.NoSuchElementException if this stack is empty
     */
    public T pop() {
        return list.removeLast();
    }

    /**
     * Replaces the element at the top of this stack.
     *
     * @param value replacement element; {@code null} is permitted
     * @return the element previously at the top of this stack
     * @throws IndexOutOfBoundsException if this stack is empty
     */
    public T replaceTop(T value) {
        return list.set(list.size() - 1, value);
    }

    /**
     * Returns the element at the top of this stack without removing it.
     *
     * @return the top element, which may be {@code null}
     * @throws java.util.NoSuchElementException if this stack is empty
     */
    public T peek() {
        return list.getLast();
    }

    /**
     * Returns whether this stack contains no elements.
     *
     * @return {@code true} if this stack is empty; otherwise {@code false}
     */
    public boolean isEmpty() {
        return list.isEmpty();
    }

    /**
     * Returns the number of elements currently in this stack.
     *
     * @return the number of elements
     */
    public int size() {
        return list.size();
    }

    /**
     * Returns the live list backing this stack.
     *
     * <p>The list is ordered from the bottom element to the top element.
     * For an ordinary stack, changes made through the returned list are
     * reflected by this stack. For {@link #EMPTY}, the returned list is
     * immutable and empty.</p>
     *
     * @return the live backing list, or an immutable empty list for {@link #EMPTY}
     */
    public List<T> getList() {
        return list;
    }
}
