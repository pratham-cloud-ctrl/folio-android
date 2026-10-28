package app.folio.reader.pdf;
import android.os.ParcelFileDescriptor;
interface IRenderer {
    boolean isIsolated();
    long openDocument(in ParcelFileDescriptor descriptor);
    int pageCount(long session);
    int[] pageSize(long session, int page);
    ParcelFileDescriptor render(long session, int page, int width);
    void closeDocument(long session);
}
