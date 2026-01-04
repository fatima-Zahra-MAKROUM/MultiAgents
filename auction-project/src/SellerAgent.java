import jade.core.Agent;
import jade.core.AID;
import jade.core.behaviours.*;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import javax.swing.*;
import java.awt.*;

public class SellerAgent extends Agent {
    private String articleName;
    private double minimumPrice;
    private SellerGUI gui;
    
    protected void setup() {
        System.out.println("Agent Vendeur " + getAID().getName() + " est prêt.");
        
        gui = new SellerGUI(this);
        gui.setVisible(true);
    }
    
    public void startAuction(String article, double minPrice) {
        this.articleName = article;
        this.minimumPrice = minPrice;
        
        DFAgentDescription template = new DFAgentDescription();
        ServiceDescription sd = new ServiceDescription();
        sd.setType("auction");
        template.addServices(sd);
        
        try {
            DFAgentDescription[] result = DFService.search(this, template);
            if (result.length > 0) {
                AID auctioneer = result[0].getName();
                
                ACLMessage request = new ACLMessage(ACLMessage.REQUEST);
                request.addReceiver(auctioneer);
                request.setContent(articleName + ";" + minimumPrice);
                request.setConversationId("auction-request");
                request.setReplyWith("request" + System.currentTimeMillis());
                send(request);
                
                gui.displayMessage("Requête envoyée au commissaire-priseur pour l'article: " + articleName);
                
                addBehaviour(new ReceiveResultBehaviour());
            } else {
                gui.displayMessage("Aucun commissaire-priseur trouvé!");
            }
        } catch (FIPAException fe) {
            fe.printStackTrace();
        }
    }
    
    private class ReceiveResultBehaviour extends CyclicBehaviour {
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchConversationId("auction-result");
            ACLMessage msg = receive(mt);
            
            if (msg != null) {
                String content = msg.getContent();
                gui.displayMessage("Résultat de l'enchère: " + content);
            } else {
                block();
            }
        }
    }
    
    protected void takeDown() {
        if (gui != null) {
            gui.dispose();
        }
        System.out.println("Agent Vendeur " + getAID().getName() + " se termine.");
    }
}

class SellerGUI extends JFrame {
    private SellerAgent agent;
    private JTextField articleField;
    private JTextField priceField;
    private JTextArea messageArea;
    
    public SellerGUI(SellerAgent a) {
        super("Agent Vendeur");
        agent = a;
        
        setLayout(new BorderLayout());
        
        // Panneau de saisie
        JPanel inputPanel = new JPanel(new GridLayout(3, 2, 5, 5));
        inputPanel.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        
        inputPanel.add(new JLabel("Article à vendre:"));
        articleField = new JTextField(20);
        inputPanel.add(articleField);
        
        inputPanel.add(new JLabel("Prix minimum:"));
        priceField = new JTextField(20);
        inputPanel.add(priceField);
        
        JButton startButton = new JButton("Lancer l'enchère");
        startButton.addActionListener(e -> {
            String article = articleField.getText().trim();
            String priceStr = priceField.getText().trim();
            
            if (!article.isEmpty() && !priceStr.isEmpty()) {
                try {
                    double price = Double.parseDouble(priceStr);
                    agent.startAuction(article, price);
                } catch (NumberFormatException ex) {
                    JOptionPane.showMessageDialog(this, "Prix invalide!");
                }
            } else {
                JOptionPane.showMessageDialog(this, "Veuillez remplir tous les champs!");
            }
        });
        inputPanel.add(startButton);
        
        add(inputPanel, BorderLayout.NORTH);
        
        messageArea = new JTextArea(10, 40);
        messageArea.setEditable(false);
        JScrollPane scrollPane = new JScrollPane(messageArea);
        scrollPane.setBorder(BorderFactory.createTitledBorder("Messages"));
        add(scrollPane, BorderLayout.CENTER);
        
        setSize(500, 400);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    }
    
    public void displayMessage(String message) {
        messageArea.append(message + "\n");
    }
}