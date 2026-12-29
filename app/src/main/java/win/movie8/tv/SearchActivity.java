package win.movie8.tv;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.recyclerview.widget.GridLayoutManager;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * TV search. When the device has a system input method the query bar is a real
 * EditText driven by that IME (Chinese, pinyin, voice, handwriting all come
 * from the system), so any literal string can be typed and sent to the remote
 * keyword search. Titles from the local pool are suggested live as the text
 * changes (pinyin initials, literal prefix and substring). On devices without
 * any input method the app falls back to the built-in A-Z / 0-9 remote keyboard.
 */
public final class SearchActivity extends RemoteActivity {
    private final ExecutorService searches=Executors.newSingleThreadExecutor();
    private final SearchRequests resultRequests=new SearchRequests();
    private Future<?> searchTask;
    private MovieAdapter adapter;
    private NavigationBar navigation;
    private EditText input;
    private boolean useSystemIme;
    private boolean suppressWatcher;
    private boolean submitted;
    private Button searchButton;
    private DpadGridView grid;
    private LinearLayout suggestions;
    private HorizontalScrollView suggestionScroll;
    private LinearLayout historyPanel;
    private GridLayout historyCards;
    private ScrollView historyScroll;
    private ImageButton clearHistory;
    private ProgressBar spinner;
    private TextView status;
    private LinearLayout keyboard;
    private List<String> localPool=new ArrayList<>();
    private long lastBack;

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        useSystemIme=hasSystemIme();
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(10),dp(4),dp(10),0);root.setBackgroundColor(Color.rgb(18,14,10));root.setClipChildren(false);
        navigation=new NavigationBar(this,"search",route->{
            if("search".equals(route)){focusKeyboardFirst();}
            else NavigationBar.open(this,route,!getWindow().getDecorView().isInTouchMode());
        });
        root.addView(navigation,new LinearLayout.LayoutParams(-1,dp(48)));

        // Query bar: a real EditText so the system IME can type any string.
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);
        input=new EditText(this);input.setId(View.generateViewId());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setHint(R.string.search_hint_letters);
        input.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this,R.color.focus_text));input.setTextSize(20);input.setTypeface(Typeface.DEFAULT_BOLD);
        // Hint turns dark on the focused cream gradient; muted warm gray otherwise.
        input.setHintTextColor(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused},new int[]{}},
                new int[]{Color.rgb(90,69,46),Color.rgb(184,168,152)}));
        input.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        input.setPadding(dp(12),0,dp(8),0);input.setBackgroundResource(R.drawable.focus_button);
        input.setSelectAllOnFocus(false);
        input.setFocusable(true);input.setFocusableInTouchMode(true);
        if(!useSystemIme) input.setShowSoftInputOnFocus(false);
        bar.addView(input,new LinearLayout.LayoutParams(0,dp(48),1));
        searchButton=button(getString(R.string.search));searchButton.setId(View.generateViewId());
        bar.addView(searchButton,new LinearLayout.LayoutParams(dp(110),dp(48)));
        root.addView(bar,new LinearLayout.LayoutParams(-1,dp(52)));
        navigation.setDownTarget(input.getId());
        input.setNextFocusUpId(navigation.buttons.findViewWithTag("search").getId());

        buildHistory(root);

        // Live suggestion strip (Chinese titles from the local pool).
        suggestionScroll=new HorizontalScrollView(this);suggestionScroll.setHorizontalScrollBarEnabled(false);suggestionScroll.setFocusable(false);
        suggestions=new LinearLayout(this);suggestions.setOrientation(LinearLayout.HORIZONTAL);
        suggestionScroll.addView(suggestions);suggestionScroll.setVisibility(View.GONE);
        root.addView(suggestionScroll,new LinearLayout.LayoutParams(-1,dp(52)));

        status=new TextView(this);status.setTextColor(Color.rgb(184,168,152));status.setTextSize(15);status.setVisibility(View.GONE);
        root.addView(status,new LinearLayout.LayoutParams(-1,-2));

        // Results grid.
        FrameLayout results=new FrameLayout(this);
        grid=new DpadGridView(this);grid.setId(View.generateViewId());grid.setPadding(0,dp(4),0,0);
        grid.setLayoutManager(new GridLayoutManager(this,5));grid.setContainHorizontalFocus(true);
        adapter=new MovieAdapter(this,this::open);grid.setAdapter(adapter);
        grid.setOnTopRowUpListener(()->{if(suggestionScroll.getVisibility()==View.VISIBLE&&suggestions.getChildCount()>0)suggestions.getChildAt(0).requestFocus();else searchButton.requestFocus();});
        results.addView(grid,new FrameLayout.LayoutParams(-1,-1));
        spinner=new ProgressBar(this);spinner.setIndeterminate(true);spinner.setFocusable(false);
        spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.rgb(255,205,150)));
        spinner.setContentDescription(getString(R.string.searching));spinner.setVisibility(View.GONE);
        results.addView(spinner,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.CENTER));
        root.addView(results,new LinearLayout.LayoutParams(-1,0,1));

        // Built-in remote keyboard only when the device exposes no input method at all.
        if(!useSystemIme){
            keyboard=buildKeyboard();
            root.addView(keyboard,new LinearLayout.LayoutParams(-1,-2));
        }

        setContentView(root);
        localPool=LocalTitleIndex.titles(this);
        searchButton.setOnClickListener(view->submitQuery());
        input.setOnClickListener(view->{if(useSystemIme)showIme();});
        input.setOnKeyListener((view,key,event)->{
            if(event.getAction()!=KeyEvent.ACTION_DOWN) return false;
            if(key==KeyEvent.KEYCODE_DPAD_DOWN){
                if(suggestionScroll.getVisibility()==View.VISIBLE&&suggestions.getChildCount()>0)suggestions.getChildAt(0).requestFocus();
                else if(historyPanel.getVisibility()==View.VISIBLE&&historyCards.getChildCount()>0)historyCards.getChildAt(0).requestFocus();
                else searchButton.requestFocus();
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_ENTER){
                if(useSystemIme)showIme();else focusKeyboardFirst();
                return true;
            }
            return false;
        });
        input.setOnEditorActionListener((view,actionId,event)->{
            if(actionId==EditorInfo.IME_ACTION_SEARCH||actionId==EditorInfo.IME_ACTION_DONE||actionId==EditorInfo.IME_ACTION_GO){
                submitQuery();
                return true;
            }
            return false;
        });
        input.setOnFocusChangeListener((view,hasFocus)->{
            if(!useSystemIme)return;
            if(hasFocus)view.postDelayed(this::showIme,120);
            else hideIme();
        });
        input.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count){}
            @Override public void afterTextChanged(Editable s){
                if(suppressWatcher)return;
                submitted=false;
                refreshSuggestions();
            }
        });
        renderHistory();
        // When arriving via the remote from the home nav bar, keep focus on the nav bar
        // (DOWN then walks into the query bar and opens the IME). Otherwise focus the input.
        if(getIntent().getBooleanExtra("navigation_focus",false)){
            navigation.post(navigation::focusCurrent);
        }else{
            input.post(input::requestFocus);
        }
    }

    private boolean hasSystemIme(){
        InputMethodManager imm=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm==null)return false;
        try{
            List<InputMethodInfo> methods=imm.getEnabledInputMethodList();
            return methods!=null&&!methods.isEmpty();
        }catch(RuntimeException error){return false;}
    }

    private void showIme(){
        if(!useSystemIme||isFinishing()||isDestroyed())return;
        InputMethodManager imm=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm!=null&&input!=null)imm.showSoftInput(input,0);
    }

    private void hideIme(){
        InputMethodManager imm=(InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE);
        if(imm!=null&&input!=null)imm.hideSoftInputFromWindow(input.getWindowToken(),0);
    }

    private String queryText(){return input==null?"":input.getText().toString();}

    private void setInputText(String value){
        suppressWatcher=true;
        input.setText(value);
        input.setSelection(input.getText().length());
        suppressWatcher=false;
    }

    /** Builds a 4-row A-Z keyboard, a 0-9 row, plus Delete and Clear. Each key is remote-navigable. */
    private LinearLayout buildKeyboard(){
        LinearLayout container=new LinearLayout(this);container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0,dp(6),0,dp(4));
        String[] rows={"ABCDEFG","HIJKLMN","OPQRSTU","VWXYZ"};
        int[] cols={7,7,7,5};
        for(int r=0;r<rows.length;r++){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER);
            String lettersRow=rows[r];
            for(int c=0;c<lettersRow.length();c++){
                final String ch=String.valueOf(lettersRow.charAt(c));
                Button key=keyButton(ch,"k_"+ch);
                key.setOnClickListener(view->typeLetter(ch));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(116),dp(46));p.setMargins(dp(3),0,dp(3),dp(3));
                row.addView(key,p);
            }
            if(r==3){
                Button del=keyButton("⌫","k_del");del.setOnClickListener(view->deleteLetter());
                Button clear=keyButton(getString(R.string.clear),"k_clear");clear.setOnClickListener(view->clearQuery());
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(150),dp(46));p.setMargins(dp(3),0,dp(3),dp(3));
                row.addView(del,p);row.addView(clear,p);
            }
            container.addView(row,new LinearLayout.LayoutParams(-1,-2));
        }
        // Numeric row for titles like "007" / "1984". Narrower keys keep the
        // 10-digit strip roughly as wide as the 7-letter rows above it.
        LinearLayout digits=new LinearLayout(this);digits.setGravity(Gravity.CENTER);
        String numberRow="1234567890";
        for(int c=0;c<numberRow.length();c++){
            final String ch=String.valueOf(numberRow.charAt(c));
            Button key=keyButton(ch,"k_"+ch);
            key.setOnClickListener(view->typeLetter(ch));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(78),dp(46));p.setMargins(dp(3),0,dp(3),dp(3));
            digits.addView(key,p);
        }
        container.addView(digits,new LinearLayout.LayoutParams(-1,-2));
        // Explicit focus navigation across the keyboard grid.
        for(int r=0;r<container.getChildCount();r++){
            LinearLayout row=(LinearLayout)container.getChildAt(r);
            for(int c=0;c<row.getChildCount();c++){
                View key=row.getChildAt(c);
                if(c>0)key.setNextFocusLeftId(row.getChildAt(c-1).getId());
                if(c<row.getChildCount()-1)key.setNextFocusRightId(row.getChildAt(c+1).getId());
                if(r>0){LinearLayout above=(LinearLayout)container.getChildAt(r-1);key.setNextFocusUpId(above.getChildAt(Math.min(c,above.getChildCount()-1)).getId());}
                if(r<container.getChildCount()-1){LinearLayout below=(LinearLayout)container.getChildAt(r+1);key.setNextFocusDownId(below.getChildAt(Math.min(c,below.getChildCount()-1)).getId());}
            }
        }
        // First row's Up goes to the query bar; numeric row's Down loops back to it.
        LinearLayout first=(LinearLayout)container.getChildAt(0);
        for(int c=0;c<first.getChildCount();c++)first.getChildAt(c).setNextFocusUpId(input.getId());
        LinearLayout last=(LinearLayout)container.getChildAt(container.getChildCount()-1);
        for(int c=0;c<last.getChildCount();c++)last.getChildAt(c).setNextFocusDownId(input.getId());
        return container;
    }

    private Button keyButton(String label,String tag){
        Button b=new Button(this);b.setId(View.generateViewId());b.setTag(tag);b.setText(label);
        b.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this,R.color.focus_text));b.setTextSize(15);b.setAllCaps(false);b.setGravity(Gravity.CENTER);
        b.setMinWidth(0);b.setMinHeight(0);b.setMinimumWidth(0);b.setMinimumHeight(0);
        b.setFocusable(true);b.setFocusableInTouchMode(false);b.setBackgroundResource(R.drawable.focus_button);
        return b;
    }

    private void focusKeyboardFirst(){
        if(useSystemIme){focusInput();return;}
        View first=keyboard==null?null:keyboard.findViewWithTag("k_A");
        if(first!=null)first.requestFocus();
    }

    private void focusInput(){if(input!=null)input.requestFocus();}

    private void typeLetter(String ch){input.append(ch.toLowerCase(java.util.Locale.ROOT));}

    private void deleteLetter(){
        Editable text=input.getText();
        if(text.length()==0)return;
        text.delete(text.length()-1,text.length());
    }

    private void clearQuery(){
        submitted=false;
        setInputText("");
        suggestions.removeAllViews();suggestionScroll.setVisibility(View.GONE);
        adapter.replace(java.util.Collections.emptyList());status.setVisibility(View.GONE);
        renderHistory();
        focusInput();
    }

    /** Instantly lists local titles matching the typed initials or literal substring (no network). */
    private void refreshSuggestions(){
        String query=queryText().trim();
        suggestions.removeAllViews();
        if(query.isEmpty()){suggestionScroll.setVisibility(View.GONE);renderHistory();return;}
        List<String> matches=LocalTitleIndex.suggest(localPool,query);
        historyPanel.setVisibility(View.GONE);
        if(matches.isEmpty()){suggestionScroll.setVisibility(View.GONE);return;}
        for(int i=0;i<matches.size();i++){
            final String title=matches.get(i);
            Button item=button(title);item.setId(View.generateViewId());item.setTextSize(14);
            item.setSingleLine(true);item.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.setOnClickListener(view->submit(title));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(210),dp(40));p.setMargins(dp(3),0,dp(3),0);
            suggestions.addView(item,p);
        }
        for(int i=0;i<suggestions.getChildCount();i++){
            View item=suggestions.getChildAt(i);
            if(i>0)item.setNextFocusLeftId(suggestions.getChildAt(i-1).getId());
            if(i<suggestions.getChildCount()-1)item.setNextFocusRightId(suggestions.getChildAt(i+1).getId());
            item.setNextFocusUpId(input.getId());
            item.setNextFocusDownId(searchButton.getId());
        }
        suggestionScroll.setVisibility(View.VISIBLE);
    }

    /** Sends the typed string as-is (Chinese, Latin or digits) to the remote keyword search. */
    private void submitQuery(){
        String query=queryText().trim();
        if(query.isEmpty()){
            if(suggestions.getChildCount()>0)suggestions.getChildAt(0).performClick();
            return;
        }
        hideIme();
        submit(query);
    }

    /** Runs the remote keyword search for a resolved Chinese title or a literal query. */
    private void submit(final String query){
        if(query.isEmpty())return;
        SearchHistory.record(this,query);
        localPool=LocalTitleIndex.titles(this);
        submitted=true;
        setInputText(query);
        suggestions.removeAllViews();suggestionScroll.setVisibility(View.GONE);
        historyPanel.setVisibility(View.GONE);
        hideIme();
        searchButton.requestFocus();
        final int request=resultRequests.next();
        if(searchTask!=null)searchTask.cancel(true);
        adapter.replace(java.util.Collections.emptyList());status.setVisibility(View.GONE);spinner.setVisibility(View.VISIBLE);
        searchTask=searches.submit(()->{
            try{
                List<Movie> data=WencaiClient.search(query);
                runOnUiThread(()->{
                    if(isDestroyed()||!resultRequests.accepts(request))return;
                    spinner.setVisibility(View.GONE);adapter.replace(data);
                    if(data.isEmpty()){status.setText(R.string.no_search_results);status.setVisibility(View.VISIBLE);}
                    else grid.post(()->{if(resultRequests.accepts(request)&&searchButton.hasFocus()&&hasWindowFocus())focusResults();});
                });
            }catch(Exception error){runOnUiThread(()->{
                if(isDestroyed()||!resultRequests.accepts(request))return;
                spinner.setVisibility(View.GONE);status.setText(getString(R.string.load_failed,error.getMessage()));status.setVisibility(View.VISIBLE);
            });}
        });
    }

    private void buildHistory(LinearLayout root){
        historyPanel=new LinearLayout(this);historyPanel.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=new TextView(this);title.setText(R.string.search_history);title.setTextColor(Color.rgb(184,168,152));title.setTextSize(14);
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title,new LinearLayout.LayoutParams(0,dp(34),1));
        clearHistory=new ImageButton(this);clearHistory.setId(View.generateViewId());clearHistory.setImageResource(R.drawable.ic_delete);
        clearHistory.setContentDescription(getString(R.string.clear_search_history));clearHistory.setBackgroundResource(R.drawable.focus_button);
        clearHistory.setImageTintList(androidx.core.content.ContextCompat.getColorStateList(this,R.color.focus_text));
        clearHistory.setNextFocusUpId(input.getId());header.addView(clearHistory,new LinearLayout.LayoutParams(dp(44),dp(34)));
        historyPanel.addView(header);historyScroll=new ScrollView(this);historyScroll.setFocusable(false);historyCards=new GridLayout(this);
        historyScroll.addView(historyCards);historyPanel.addView(historyScroll,new LinearLayout.LayoutParams(-1,dp(40)));
        root.addView(historyPanel,new LinearLayout.LayoutParams(-1,-2));
        clearHistory.setOnClickListener(view->new android.app.AlertDialog.Builder(this).setMessage(R.string.confirm_clear_search_history).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.clear,(dialog,which)->{SearchHistory.clear(this);renderHistory();focusKeyboardFirst();}).show());
    }

    private void renderHistory(){
        List<String> terms=SearchHistory.items(this);historyCards.removeAllViews();
        historyPanel.setVisibility(terms.isEmpty()||!queryText().isEmpty()?View.GONE:View.VISIBLE);
        int columns=Math.max(2,Math.min(6,getResources().getDisplayMetrics().widthPixels/dp(180)));
        historyCards.setColumnCount(columns);
        for(int i=0;i<terms.size();i++){
            final String term=terms.get(i);Button card=button(term);card.setId(View.generateViewId());card.setTextSize(14);
            card.setSingleLine(true);card.setEllipsize(android.text.TextUtils.TruncateAt.END);
            GridLayout.LayoutParams params=new GridLayout.LayoutParams();params.width=0;params.height=dp(40);
            params.rowSpec=GridLayout.spec(i/columns);params.columnSpec=GridLayout.spec(i%columns,GridLayout.FILL,1f);params.setMargins(dp(2),dp(2),dp(2),dp(2));
            historyCards.addView(card,params);
            card.setOnClickListener(view->submit(term));
            card.setOnLongClickListener(view->{new android.app.AlertDialog.Builder(this).setMessage(R.string.confirm_delete_search_history).setNegativeButton(R.string.cancel,null).setPositiveButton(R.string.delete,(dialog,which)->{SearchHistory.delete(this,term);renderHistory();if(historyCards.getChildCount()>0)historyCards.getChildAt(0).requestFocus();else focusKeyboardFirst();}).show();return true;});
        }
        for(int i=0;i<terms.size();i++){
            View card=historyCards.getChildAt(i);
            card.setNextFocusLeftId(historyCards.getChildAt(HorizontalGridFocus.target(i,terms.size(),columns,-1)).getId());
            card.setNextFocusRightId(historyCards.getChildAt(HorizontalGridFocus.target(i,terms.size(),columns,1)).getId());
            card.setNextFocusUpId(input.getId());
            card.setNextFocusDownId(useSystemIme?searchButton.getId():keyboard!=null&&keyboard.getChildCount()>0?keyboard.getChildAt(0).findViewWithTag("k_A").getId():card.getId());
        }
        if(!terms.isEmpty())clearHistory.setNextFocusDownId(historyCards.getChildAt(Math.min(columns,terms.size())-1).getId());
        historyScroll.getLayoutParams().height=dp(40*Math.min(2,Math.max(1,(terms.size()+columns-1)/columns)));
        historyScroll.requestLayout();
    }

    private void focusResults(){androidx.recyclerview.widget.RecyclerView.ViewHolder item=grid.findViewHolderForAdapterPosition(0);if(item!=null)item.itemView.requestFocus();else searchButton.requestFocus();}
    private Button button(String title){Button b=new Button(this);b.setText(title);b.setTextColor(androidx.core.content.ContextCompat.getColorStateList(this,R.color.focus_text));b.setAllCaps(false);b.setFocusable(true);b.setFocusableInTouchMode(false);b.setBackgroundResource(R.drawable.focus_button);b.setMinHeight(0);b.setMinimumHeight(0);return b;}

    @Override public void onBackPressed(){
        if(!submitted&&!queryText().isEmpty()){clearQuery();return;}
        if(suggestionScroll.getVisibility()==View.VISIBLE){suggestions.removeAllViews();suggestionScroll.setVisibility(View.GONE);renderHistory();return;}
        if(adapter.getItemCount()>0){adapter.replace(java.util.Collections.emptyList());grid.scrollTo(0,0);submitted=false;focusInput();return;}
        if(System.currentTimeMillis()-lastBack<1800){super.onBackPressed();return;}
        lastBack=System.currentTimeMillis();
        navigation.focusCurrent();
    }
    @Override protected void onDestroy(){hideIme();resultRequests.next();if(searchTask!=null)searchTask.cancel(true);searches.shutdownNow();super.onDestroy();}
    private void open(Movie movie){Intent intent=new Intent(this,PlayerActivity.class);intent.putExtra("id",movie.id);intent.putExtra("name",movie.name);intent.putExtra("poster",movie.poster);intent.putExtra("remarks",movie.remarks);startActivity(intent);}
    private int dp(int value){return(int)(value*getResources().getDisplayMetrics().density+.5f);}
}
