package com.bithead.shelter.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.bithead.shelter.R

/** The gold waveform occupies the middle of a square launcher image. */
@Composable
internal fun VaaniMark(width: Dp) {
    Image(painterResource(R.drawable.vaani_mark), contentDescription = null,
        modifier = Modifier.size(width, width * 0.64f).clip(RoundedCornerShape(20)),
        contentScale = ContentScale.Crop)
}
