/*
 * Copyright (C) 2026 Netkas
 * Copyright (C) 2022-2026 Nosial
 *
 * This program is free software; you can redistribute it and/or modify it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package net.nosial.socialbox.client.abstracts;

import com.fasterxml.jackson.core.type.TypeReference;
import net.nosial.socialbox.client.SocialboxClient;
import net.nosial.socialbox.enums.StandardError;
import net.nosial.socialbox.enums.StandardMethod;
import net.nosial.socialbox.exceptions.SocialboxException;

import java.util.LinkedHashMap;
import java.util.Map;

public abstract class AbstractMethods
{
    protected final SocialboxClient client;

    /**
     * Creates a method group.
     *
     * @param client The client.
     */
    protected AbstractMethods(SocialboxClient client)
    {
        this.client = client;
    }

    /**
     * Calls a method and converts the result.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result, null if the server returned none.
     * @throws SocialboxException If the server answered with an error.
     */
    protected <T> T call(StandardMethod method, Map<String, Object> parameters, Class<T> type)
    {
        return this.client.call(method, parameters, type);
    }

    /**
     * Calls a method and converts the result to a generic type.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @param type The result type.
     * @param <T> The result type.
     * @return The result, null if the server returned none.
     * @throws SocialboxException If the server answered with an error.
     */
    protected <T> T call(StandardMethod method, Map<String, Object> parameters, TypeReference<T> type)
    {
        return this.client.call(method, parameters, type);
    }

    /**
     * Calls a method whose result is a boolean.
     *
     * @param method The method.
     * @param parameters The parameters, may be null.
     * @return True if the server returned true.
     * @throws SocialboxException If the server answered with an error.
     */
    protected boolean callBoolean(StandardMethod method, Map<String, Object> parameters)
    {
        return Boolean.TRUE.equals(this.client.call(method, parameters, Boolean.class));
    }

    /**
     * Answers a challenge method, mapping a wrong answer to false.
     *
     * @param method The challenge method.
     * @param parameters The answer.
     * @return True if the answer was correct, false if not.
     * @throws SocialboxException If the server answered with any other error.
     */
    protected boolean callAnswer(StandardMethod method, Map<String, Object> parameters)
    {
        try
        {
            return this.callBoolean(method, parameters);
        }
        catch(SocialboxException e)
        {
            if(e.getError() == StandardError.INCORRECT_ANSWER)
            {
                return false;
            }

            throw e;
        }
    }

    /**
     * Builds a parameter map from alternating names and values, leaving out null values.
     *
     * @param namesAndValues Alternating parameter names and values.
     * @return The parameter map.
     */
    public static Map<String, Object> parameters(Object... namesAndValues)
    {
        if(namesAndValues.length % 2 != 0)
        {
            throw new IllegalArgumentException("Parameters come in name and value pairs");
        }

        Map<String, Object> parameters = new LinkedHashMap<>();
        for(int i = 0; i < namesAndValues.length; i += 2)
        {
            if(namesAndValues[i + 1] != null)
            {
                parameters.put(String.valueOf(namesAndValues[i]), namesAndValues[i + 1]);
            }
        }

        return parameters;
    }
}
