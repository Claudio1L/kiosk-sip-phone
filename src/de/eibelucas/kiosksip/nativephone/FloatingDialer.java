// SPDX-License-Identifier: Apache-2.0
package de.eibelucas.kiosksip.nativephone;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import me.jxl.kiosk.plugins.*;
import java.util.ArrayList;
import java.util.List;

/** One persistent native view: the floating button expands in place, without a WebView. */
final class FloatingDialer implements OverlayFactory {
    interface Actions { void toggle();void dial(String number);void hangup();void answer();void mute();void activity(); }
    private final DialerModel model;
    private final Actions actions;
    private final PhoneText text;
    private final String[] quickNames,quickNumbers;
    private LinearLayout root, panel, keypad,quickRow;
    private FrameLayout input;
    private ScrollView scroll;
    private Button chip,call,end,accept,mute,backspace,collapse;
    private TextView status,peer;
    private EditText number;
    private final List<Button> digits=new ArrayList<>();
    private KsTheme theme;
    private float layoutScale=1f;
    private int unit(float dp){return theme.px(dp*layoutScale);}
    private volatile Context audioContext;
    private boolean editing;
    FloatingDialer(DialerModel model,Actions actions,PhoneText text,String[] quickNames,String[] quickNumbers){this.model=model;this.actions=actions;this.text=text;this.quickNames=quickNames;this.quickNumbers=quickNumbers;}
    public View create(Context context,KsTheme theme){
        audioContext=context.getApplicationContext();
        this.theme=theme;digits.clear();
        android.util.DisplayMetrics metrics=context.getResources().getDisplayMetrics();
        float heightDp=metrics.heightPixels/metrics.density;
        layoutScale=Math.max(0.5f,Math.min(1.3f,(heightDp-24f)/385f));
        root=new LinearLayout(context);root.setOrientation(LinearLayout.VERTICAL);root.setGravity(model.expanded?Gravity.CENTER:Gravity.END);
        panel=new LinearLayout(context);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(unit(16),unit(12),unit(16),unit(12));
        collapse=button(context,"Close","mdi:chevron-down");collapse.setText("");collapse.setOnClickListener(v->actions.toggle());
        status=new TextView(context);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setPadding(0,theme.px(6),0,theme.px(10));panel.addView(status);
        peer=new TextView(context);panel.addView(peer);
        input=new FrameLayout(context);
        number=new EditText(context);number.setSingleLine(true);number.setHint(text.get("Dial a number"));number.setInputType(InputType.TYPE_CLASS_PHONE);number.setSelectAllOnFocus(false);
        number.setShowSoftInputOnFocus(false);
        number.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(20)});
        number.setContentDescription(text.get("Destination number"));number.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int count,int after){}public void onTextChanged(CharSequence s,int st,int before,int count){if(!editing&&!model.active()){model.number=s.toString();call.setEnabled(model.canDial());actions.activity();}}public void afterTextChanged(android.text.Editable e){}});
        number.setOnTouchListener((v,event)->{if(event.getAction()==android.view.MotionEvent.ACTION_DOWN)actions.activity();return false;});
        input.addView(number,new FrameLayout.LayoutParams(-1,unit(64)));
        backspace=button(context,"Delete digit","mdi:backspace-outline");backspace.setText("");backspace.setOnClickListener(v->{model.delete();refresh();actions.activity();});
        FrameLayout.LayoutParams deletePosition=new FrameLayout.LayoutParams(unit(48),unit(48),Gravity.RIGHT|Gravity.CENTER_VERTICAL);deletePosition.rightMargin=unit(48);input.addView(backspace,deletePosition);
        input.addView(collapse,new FrameLayout.LayoutParams(unit(48),unit(48),Gravity.RIGHT|Gravity.CENTER_VERTICAL));panel.addView(input);
        quickRow=new LinearLayout(context);quickRow.setOrientation(LinearLayout.VERTICAL);quickRow.setGravity(Gravity.CENTER_VERTICAL);
        for(int i=0;i<quickNumbers.length;i++){
            final String value=quickNumbers[i];
            if(value==null||!value.matches("\\+?[0-9*#]{3,20}"))continue;
            String label=quickNames[i]==null||quickNames[i].isEmpty()?value:quickNames[i];
            Button quick=button(context,label,null);theme.stylePill(quick,true);quick.setText(label);quick.setTextSize(19.5f*layoutScale);quick.setSingleLine(true);quick.setEllipsize(android.text.TextUtils.TruncateAt.END);quick.setPadding(unit(4),0,unit(4),0);quick.setMinWidth(0);quick.setMinimumWidth(0);quick.setMinHeight(0);quick.setMinimumHeight(0);
            quick.setOnClickListener(v->{if(!model.active()){model.number=value;refresh();actions.activity();actions.dial(value);}});
            LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(-1,unit(48));qp.setMargins(0,unit(3),0,unit(3));quickRow.addView(quick,qp);
        }
        String[] keys={"1","2","3","4","5","6","7","8","9","*","0","#"};
        keypad=new LinearLayout(context);keypad.setOrientation(LinearLayout.VERTICAL);panel.addView(keypad,new LinearLayout.LayoutParams(-1,-2));
        for(int row=0;row<4;row++){
            LinearLayout line=new LinearLayout(context);
            for(int col=0;col<3;col++){String digit=keys[row*3+col];Button b=button(context,digit,null);b.setOnClickListener(v->{model.digit(digit);refresh();actions.activity();});if(digit.equals("0")){b.setContentDescription(text.get("0, hold for plus"));b.setOnLongClickListener(v->{model.plus();refresh();actions.activity();return true;});}LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,unit(56),1);p.setMargins(unit(3),0,unit(3),0);line.addView(b,p);digits.add(b);}
            keypad.addView(line,new LinearLayout.LayoutParams(-1,-2));
        }
        call=button(context,"Call","mdi:phone");call.setOnClickListener(v->actions.dial(number.getText().toString()));panel.addView(call,full());
        accept=button(context,"Answer","mdi:phone");accept.setOnClickListener(v->actions.answer());panel.addView(accept,full());
        mute=button(context,"Mute","mdi:microphone-off");mute.setOnClickListener(v->actions.mute());panel.addView(mute,full());
        end=button(context,"Hang up","mdi:phone-hangup");end.setOnClickListener(v->actions.hangup());panel.addView(end,full());
        scroll=new ScrollView(context){protected void onMeasure(int w,int h){int limit=Math.max(unit(100),context.getResources().getDisplayMetrics().heightPixels-unit(24));if(View.MeasureSpec.getMode(h)!=View.MeasureSpec.UNSPECIFIED)limit=Math.min(limit,View.MeasureSpec.getSize(h));super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST));}};
        scroll.setFillViewport(false);scroll.addView(panel);
        int screenWidth=context.getResources().getDisplayMetrics().widthPixels;
        int quickWidth=quickRow.getChildCount()>0&&model.expanded?unit(125):0;
        int width=Math.max(1,Math.min(theme.px(model.expanded?650:304),screenWidth-theme.px(32)-quickWidth));
        LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.HORIZONTAL);content.setGravity(Gravity.CENTER_VERTICAL);
        if(quickRow.getChildCount()>0)content.addView(quickRow,new LinearLayout.LayoutParams(quickWidth,-2));
        content.addView(scroll,new LinearLayout.LayoutParams(width,-2));
        root.addView(content,new LinearLayout.LayoutParams(-2,-2));
        chip=button(context,"Open phone","mdi:phone");chip.setOnClickListener(v->actions.toggle());
        LinearLayout.LayoutParams chipParams=new LinearLayout.LayoutParams(theme.px(44),theme.px(44));chipParams.topMargin=theme.px(8);root.addView(chip,chipParams);
        style(theme);refresh();return root;
    }
    private LinearLayout.LayoutParams full(){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,unit(48));p.topMargin=unit(8);return p;}
    private Button button(Context c,String label,String icon){Button b=new Button(c);b.setAllCaps(false);b.setText(text.get(label));b.setContentDescription(text.get(label));b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(theme.px(8),0,theme.px(8),0);if(icon!=null){Drawable d=theme.icon(icon,"onSurface");if(d!=null){b.setCompoundDrawablesWithIntrinsicBounds(d,null,null,null);}}theme.stylePill(b,false);return b;}
    private void iconOnly(Button button,String icon,boolean filled){
        // Foreground gravity centers the icon in the actual touch target, independent of text layout.
        button.setText("");button.setCompoundDrawables(null,null,null,null);
        button.setPadding(0,0,0,0);button.setMinWidth(0);button.setMinimumWidth(0);button.setMinHeight(0);button.setMinimumHeight(0);
        Drawable image=theme.icon(icon,filled?"onPrimary":"primary");
        if(image==null)image=theme.icon("mdi:phone",filled?"onPrimary":"primary");
        button.setForeground(image);button.setForegroundGravity(Gravity.CENTER);
    }
    void refresh(){
        if(root==null)return;
        scroll.setVisibility(model.expanded?View.VISIBLE:View.GONE);
        chip.setVisibility(model.expanded?View.GONE:View.VISIBLE);
        editing=true;if(!number.getText().toString().equals(model.number)){number.setText(model.number);number.setSelection(number.length());}editing=false;
        number.setEnabled(!model.active());backspace.setEnabled(!model.active());
        input.setVisibility(model.active()?View.GONE:View.VISIBLE);
        quickRow.setVisibility(model.expanded&&!model.active()?View.VISIBLE:View.GONE);
        keypad.setVisibility(model.active()?View.GONE:View.VISIBLE);
        status.setText(model.label());peer.setText(model.active()?model.peer:"");peer.setVisibility(model.active()?View.VISIBLE:View.GONE);
        status.setVisibility(model.active()?View.VISIBLE:View.GONE);
        theme.styleText(status,(model.active()?18:13)*layoutScale,400,"onSurfaceVariant");status.setGravity(model.active()?Gravity.CENTER:Gravity.START);status.setPadding(0,unit(model.active()?20:6),0,unit(model.active()?14:10));
        theme.styleText(peer,(model.active()?32:22)*layoutScale,500,"onSurface");peer.setGravity(model.active()?Gravity.CENTER:Gravity.START);peer.setPadding(0,unit(model.active()?16:0),0,unit(model.active()?24:0));
        for(Button b:new Button[]{accept,mute,end}){LinearLayout.LayoutParams p=(LinearLayout.LayoutParams)b.getLayoutParams();p.height=unit(model.active()?60:48);b.setLayoutParams(p);b.setTextSize((model.active()?19:14.5f)*layoutScale);}
        for(Button digit:digits)digit.setVisibility(model.active()?View.GONE:View.VISIBLE);
        call.setVisibility(model.active()?View.GONE:View.VISIBLE);call.setEnabled(model.canDial());
        accept.setVisibility(model.state.equals("incoming")?View.VISIBLE:View.GONE);
        mute.setVisibility(model.state.equals("connected")?View.VISIBLE:View.GONE);mute.setText(text.get(model.muted?"Unmute microphone":"Mute"));mute.setContentDescription(text.get(model.muted?"Unmute microphone":"Mute"));mute.setSelected(model.muted);
        end.setVisibility(model.active()?View.VISIBLE:View.GONE);end.setText(text.get(model.state.equals("incoming")?"Decline":model.state.equals("connected")?"Hang up":"Cancel"));end.setContentDescription(end.getText());
        chip.setContentDescription(text.get(model.active()?"Show call":"Open phone"));
        if(chip.isSelected()!=model.active()){chip.setSelected(model.active());iconOnly(chip,model.active()?"mdi:phone-in-talk":"mdi:phone",true);}
        chip.setAlpha(model.registered||model.active()?1f:.6f);
        root.requestLayout();
    }
    private void style(KsTheme next){theme=next;if(panel==null)return;panel.setBackground(theme.card());root.setBackground(model.expanded?theme.card():null);theme.styleText(status,13*layoutScale,400,"onSurfaceVariant");theme.styleText(peer,22*layoutScale,500,"onSurface");theme.styleText(number,24*layoutScale,400,"onSurface");number.setPadding(unit(4),0,unit(96),0);for(Button b:digits){theme.stylePill(b,false);b.setPadding(0,0,0,0);b.setMinHeight(0);b.setMinimumHeight(0);b.setTextSize(26*layoutScale);b.setTypeface(android.graphics.Typeface.create(b.getTypeface(),android.graphics.Typeface.BOLD));}for(Button b:new Button[]{call,accept,chip})theme.stylePill(b,true);theme.stylePill(mute,false);theme.stylePill(end,false);for(Button b:new Button[]{call,accept,mute,end}){b.setPadding(unit(8),0,unit(8),0);b.setMinHeight(0);b.setMinimumHeight(0);b.setTextSize(14.5f*layoutScale);}end.setTextColor(theme.color("error"));theme.stylePill(collapse,false);theme.stylePill(backspace,false);iconOnly(chip,model.active()?"mdi:phone-in-talk":"mdi:phone",true);iconOnly(collapse,"mdi:chevron-down",false);iconOnly(backspace,"mdi:backspace-outline",false);}
    public void onThemeChanged(View view,KsTheme theme){if(view==root){style(theme);refresh();}}
    public void onDestroy(View view){if(view==root){root=null;panel=null;digits.clear();}}
    Context audioContext(){return audioContext;}
}
