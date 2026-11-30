/*
 Copyright (c) 2006-2025 the original author or authors.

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
 */

package org.webharvest.events;

import static org.testng.AssertJUnit.assertNotNull;
import static org.testng.AssertJUnit.assertSame;

import org.testng.annotations.Test;

public class ScraperExecutionExitEventTest {

    private static final String message = "Cookie monster";

    @Test(expectedExceptions=IllegalArgumentException.class)
    public void constructorIfNullMessage() {
        new ScraperExecutionExitEvent(null);
    }

    @Test
    public void carriesHarvesterOwnerWhenConstructedForAnExecution() {
        org.webharvest.Harvester harvester = org.mockito.Mockito.mock(
                org.webharvest.Harvester.class);
        ScraperExecutionExitEvent event = new ScraperExecutionExitEvent(harvester, message);
        assertSame("Unexpected Harvester owner.", harvester, event.getHarvester());
    }

    @Test
    public void getMessage() {
        final ScraperExecutionExitEvent event =
            new ScraperExecutionExitEvent(message);

        final String result = event.getMessage();
        assertNotNull("Message is null.", result);
        assertSame("Unexpected message.", message, result);
    }

}
