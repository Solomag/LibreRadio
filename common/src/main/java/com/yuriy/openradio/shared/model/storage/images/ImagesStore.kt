/*
 * Copyright 2021, 2022 The "Open Radio" Project. Author: Chernyshov Yuriy
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.yuriy.openradio.shared.model.storage.images

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.yuriy.openradio.shared.utils.AppUtils

object ImagesStore {

    /**
     * Base value for MIME type of the content provided.
     */
    private const val MIME_TYPE_BASE = "com.yuriy.provider"

    /**
     * The MIME type for images.
     */
    const val CONTENT_TYPE_IMAGE = "${ContentResolver.CURSOR_ITEM_BASE_TYPE}/$MIME_TYPE_BASE.image"

    /**
     * The unknown MIME type.
     */
    const val CONTENT_TYPE_UNKNOWN = "${ContentResolver.CURSOR_ITEM_BASE_TYPE}/$MIME_TYPE_BASE.unknown"

    /**
     * The authority of the provider: "<application ID>.images" (manifest: ${applicationId}.images), so the
     * debug build (".debug" ID) installs next to the release one. Set by [init] before any use.
     */
    @Volatile
    private var AUTHORITY = "io.github.solomag.libreradio.images"

    /**
     * Uri to the authority for the this provider.
     */
    val AUTHORITY_URI: Uri
        get() = Uri.parse("content://$AUTHORITY")

    /**
     * Called by the provider and the application before anything else (the provider is created first).
     */
    fun init(context: Context) {
        AUTHORITY = authorityOf(context.packageName)
    }

    fun authorityOf(packageName: String) = "$packageName.images"

    private const val PATH_DELETE = "delete"

    private const val QUERY_PARAM_ID = "id"

    private const val QUERY_PARAM_URL = "url"

    private const val QUERY_PARAM_SIG = "sig"

    private val signer = ImageUriSigner()

    fun getDeleteUri(id: String): Uri {
        return AUTHORITY_URI.buildUpon()
            .appendPath(PATH_DELETE)
            .appendQueryParameter(QUERY_PARAM_ID, id)
            .build()
    }

    fun buildImageUri(id: String, url: String): Uri {
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_CONTENT)
            .authority(AUTHORITY)
            .appendQueryParameter(QUERY_PARAM_ID, id)
            .appendQueryParameter(QUERY_PARAM_URL, Uri.encode(url))
            .appendQueryParameter(QUERY_PARAM_SIG, signer.sign(id, url))
            .build()
    }

    /**
     * True when [uri] was built by [buildImageUri] in this process, so its url may be downloaded.
     */
    fun isSigned(uri: Uri): Boolean {
        return signer.isValid(getId(uri), getImageUrl(uri), uri.getQueryParameter(QUERY_PARAM_SIG))
    }

    fun getId(uri: Uri): String {
        return uri.getQueryParameter(QUERY_PARAM_ID) ?: AppUtils.EMPTY_STRING
    }

    fun getImageUrl(uri: Uri?): String {
        if (uri == null) {
            return AppUtils.EMPTY_STRING
        }
        return Uri.decode(uri.getQueryParameter(QUERY_PARAM_URL)) ?: AppUtils.EMPTY_STRING
    }

    fun isAuthorised(uri: Uri): Boolean {
        return uri.authority == AUTHORITY
    }
}
