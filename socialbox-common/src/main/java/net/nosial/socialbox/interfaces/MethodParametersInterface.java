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

package net.nosial.socialbox.interfaces;

/**
 * Implemented by the parameter record of an RPC method, naming the method's result type. The record of method
 * {@code inboxList} is {@code objects.methods.InboxMethods.InboxList}, nested in its function set's holder class.
 * The server's method implementations take the record and return {@code R}, so javac keeps the two in step.
 *
 * @param <R> The method's result type.
 */
public interface MethodParametersInterface<R>
{
}
